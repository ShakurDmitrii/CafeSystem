import { useEffect, useMemo, useRef, useState } from "react";
import { API_BASE_URL } from "../../../auth";
import styles from "./CashierPage.module.css";
import {
    formatDate,
    formatMoney,
    formatReadyAt,
    getOrderEditBlockReason,
    parseBusinessDateTime
} from "./cashier-page/cashierUtils";
import { unitLabel } from "../../../utils/units";

async function loadOrderDishes(orderId) {
    if (!orderId) return [];

    try {
        const orderResponse = await fetch(`${API_BASE_URL}/api/orders/${orderId}`);
        if (orderResponse.ok) {
            const payload = await orderResponse.json();
            if (Array.isArray(payload?.items) && payload.items.length > 0) return payload.items;
        }

        const fallbackResponse = await fetch(`${API_BASE_URL}/api/shifts/getDish/${orderId}`);
        if (!fallbackResponse.ok) throw new Error(`HTTP ${fallbackResponse.status}`);
        const payload = await fallbackResponse.json();
        return Array.isArray(payload) ? payload : [];
    } catch (error) {
        console.error("Не удалось загрузить позиции заказа:", error);
        return [];
    }
}

async function saveDelay(orderId, delayMinutes) {
    try {
        const response = await fetch(`${API_BASE_URL}/api/orders/${orderId}/timeDelay`, {
            method: "PATCH",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ delayMinutes })
        });
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
    } catch (error) {
        console.error("Не удалось сохранить задержку заказа:", error);
    }
}

function getOrderStartTimestamp(order) {
    // Backend пишет created_at в зоне бизнеса (app.business-zone = Europe/Moscow, UTC+3) без смещения.
    return parseBusinessDateTime(order.created_at || order.createdAt) ?? Date.now();
}

function formatDuration(totalSeconds) {
    const seconds = Math.max(0, Math.floor(totalSeconds));
    const hours = Math.floor(seconds / 3600);
    const minutes = Math.floor((seconds % 3600) / 60);
    const rest = seconds % 60;
    const mmss = `${minutes.toString().padStart(2, "0")}:${rest.toString().padStart(2, "0")}`;
    return hours > 0 ? `${hours}:${mmss}` : mmss;
}

function getDebtStatus(dateString) {
    if (!dateString) return null;
    const paymentDate = new Date(dateString);
    const today = new Date();
    paymentDate.setHours(0, 0, 0, 0);
    today.setHours(0, 0, 0, 0);
    const days = Math.round((paymentDate - today) / 86400000);

    if (days < 0) return { tone: "overdue", label: `${Math.abs(days)} дн. просрочки` };
    if (days === 0) return { tone: "today", label: "Оплатить сегодня" };
    return { tone: "future", label: `Через ${days} дн.` };
}

export default function OrderCard({
    order,
    markOrderReady,
    onPrintOrderNumber,
    onPrintOrderDetails,
    onUpdatePayment,
    onRequestCashPayment,
    onIssueOrder,
    onEditOrder,
    editingOrderId = null
}) {
    const hasInlineItems = Array.isArray(order.items)
        && order.items.some((item) => item?.dishName || item?.name || item?.title);
    const [items, setItems] = useState(() => (Array.isArray(order.items) ? order.items : []));
    const [itemsLoaded, setItemsLoaded] = useState(hasInlineItems);
    const isIssued = Boolean(order.date_issue || order.dateIssue);
    const isReady = Boolean(order.status);
    const isPaid = order.paid === true;
    const isEditing = editingOrderId != null && Number(editingOrderId) === Number(order.orderId);
    const editBlockReason = getOrderEditBlockReason(order);
    const debtStatus = getDebtStatus(order.debtPaymentDate);
    const startedAt = useMemo(
        () => getOrderStartTimestamp({
            createdAt: order.createdAt,
            created_at: order.created_at
        }),
        [order.createdAt, order.created_at]
    );
    const [secondsPassed, setSecondsPassed] = useState(() => (
        isReady ? 0 : Math.max(0, Math.floor((Date.now() - startedAt) / 1000))
    ));
    const [delayMinutes, setDelayMinutes] = useState(Number(order.timeDelay || 0));
    const [busyAction, setBusyAction] = useState("");
    const [message, setMessage] = useState(null);
    const previousDelayRef = useRef(Number(order.timeDelay || 0));
    const readyAtTimestamp = useMemo(() => parseBusinessDateTime(order.readyAt), [order.readyAt]);
    // Сколько секунд от создания до момента «должен быть готов».
    const planSeconds = readyAtTimestamp != null
        ? Math.max(0, Math.round((readyAtTimestamp - startedAt) / 1000))
        : Number(order.time || 0) * 60;
    const isDelayed = !isReady && planSeconds > 0 && secondsPassed >= planSeconds;

    useEffect(() => {
        if (hasInlineItems) {
            setItems(order.items);
            setItemsLoaded(true);
            return;
        }

        let cancelled = false;
        setItemsLoaded(false);
        loadOrderDishes(order.orderId).then((result) => {
            if (!cancelled) {
                setItems(result);
                setItemsLoaded(true);
            }
        });
        return () => { cancelled = true; };
    }, [hasInlineItems, order.items, order.orderId]);

    useEffect(() => {
        setDelayMinutes(Number(order.timeDelay || 0));
        previousDelayRef.current = Number(order.timeDelay || 0);
    }, [order.orderId, order.timeDelay]);

    useEffect(() => {
        if (isReady) {
            setSecondsPassed(0);
            return undefined;
        }

        const updateElapsed = () => {
            setSecondsPassed(Math.max(0, Math.floor((Date.now() - startedAt) / 1000)));
        };
        updateElapsed();
        const interval = window.setInterval(updateElapsed, 1000);
        return () => window.clearInterval(interval);
    }, [isReady, startedAt]);

    useEffect(() => {
        if (isReady || !planSeconds) return;
        const nextDelay = Math.max(0, Math.floor((secondsPassed - planSeconds) / 60));
        if (nextDelay <= previousDelayRef.current) return;
        previousDelayRef.current = nextDelay;
        setDelayMinutes(nextDelay);
        saveDelay(order.orderId, nextDelay);
    }, [isReady, order.orderId, planSeconds, secondsPassed]);

    const timer = useMemo(() => {
        if (isReady || !planSeconds) return null;
        if (isDelayed) {
            return { delayed: true, value: `+${formatDuration(secondsPassed - planSeconds)}` };
        }
        return { delayed: false, value: formatDuration(planSeconds - secondsPassed) };
    }, [isDelayed, isReady, planSeconds, secondsPassed]);
    const planLabel = order.readyAt
        ? `К ${formatReadyAt(order.readyAt)}`
        : `План: ${order.time} мин`;

    const paymentType = String(order.paymentType || "").toLowerCase();
    const paymentLabel = paymentType === "cash"
        ? "Наличные"
        : paymentType === "transfer"
            ? "Перевод"
            : "Не оплачено";

    const runAction = async (actionName, action, successText) => {
        if (!action || busyAction) return;
        setBusyAction(actionName);
        setMessage(null);
        try {
            const result = await action();
            if (result !== false) setMessage({ type: "success", text: successText });
        } catch (error) {
            setMessage({ type: "error", text: error.message || "Операция не выполнена" });
        } finally {
            setBusyAction("");
        }
    };

    return (
        <article
            className={[
                styles.orderCard,
                isReady ? styles.ready : styles.cooking,
                isDelayed ? styles.orderCardDelayed : "",
                !isPaid ? styles.orderCardUnpaid : "",
                isIssued ? styles.orderCardIssued : "",
                isEditing ? styles.orderCardEditing : ""
            ].filter(Boolean).join(" ")}
        >
            <header className={styles.orderCardHeader}>
                <div>
                    <span className={styles.orderCardKicker}>{isIssued ? "Выдан" : isReady ? "К выдаче" : "На кухне"}</span>
                    <strong className={styles.orderCardNumber}>#{order.orderId}</strong>
                </div>
                <div className={styles.orderCardBadges}>
                    {order.duty && <span className={styles.debtBadge}>Долг</span>}
                    <span className={isPaid ? styles.paidBadge : styles.unpaidBadge}>
                        {isPaid ? paymentLabel : "Ждёт оплаты"}
                    </span>
                </div>
            </header>

            {timer && (
                <div className={timer.delayed ? styles.timerDelayed : styles.timerRunning}>
                    <span>{timer.delayed ? "Задержка" : "Осталось"}</span>
                    <strong>{timer.value}</strong>
                    <small>{planLabel}</small>
                </div>
            )}

            {order.duty && order.debtPaymentDate && (
                <div className={`${styles.debtDue} ${styles[debtStatus?.tone || "future"]}`}>
                    <span>Оплата до {formatDate(order.debtPaymentDate)}</span>
                    <strong>{debtStatus?.label}</strong>
                </div>
            )}

            <div className={styles.orderCardItems}>
                {items.length > 0 ? items.map((item, index) => {
                    const qty = Number(item.qty || 1);
                    const price = Number(item.price || item.cost || 0);
                    return (
                        <div key={`${item.dishId || item.id || index}-${index}`}>
                            <span>{item.dishName || item.name || "Позиция"} <b>× {qty}</b></span>
                            <strong>{formatMoney(price * qty)}</strong>
                        </div>
                    );
                }) : (
                    <span className={styles.orderCardEmpty}>
                        {itemsLoaded ? "В заказе нет позиций" : "Загружаем позиции…"}
                    </span>
                )}
            </div>

            {Array.isArray(order.consumables) && order.consumables.length > 0 ? (
                <div className={styles.orderCardConsumables}>
                    <strong>Комплектация · {order.personCount || 1} перс.</strong>
                    {order.consumables.map((item) => (
                        <span key={item.productId}>
                            {item.productName}: {Number(item.actualQuantity || 0).toLocaleString("ru-RU")} {unitLabel(item.baseUnit)}
                            {Number(item.surchargeAmount || 0) > 0 ? ` · +${formatMoney(item.surchargeAmount)}` : ""}
                        </span>
                    ))}
                </div>
            ) : null}

            <div className={styles.orderCardTotal}>
                <span>Итого</span>
                <strong>{formatMoney(order.amount)}</strong>
            </div>

            <dl className={styles.orderCardMeta}>
                <div><dt>Получение</dt><dd>{order.type ? "Доставка" : "В заведении"}</dd></div>
                {order.clientName && <div><dt>Гость</dt><dd>{order.clientName}</dd></div>}
                {order.clientPhone && <div><dt>Телефон</dt><dd>{order.clientPhone}</dd></div>}
                {Number(delayMinutes) > 0 && <div><dt>Задержка</dt><dd>{delayMinutes} мин</dd></div>}
                {isPaid && order.paymentType === "cash" && order.cashReceived != null && (
                    <div><dt>Получено</dt><dd>{formatMoney(order.cashReceived)}</dd></div>
                )}
                {isPaid && order.paymentType === "cash" && order.cashChange != null && (
                    <div><dt>Сдача</dt><dd>{formatMoney(order.cashChange)}</dd></div>
                )}
            </dl>

            {!isPaid && !order.duty && (
                <div className={styles.orderPaymentRow}>
                    <span>Принять оплату</span>
                    <button
                        className={styles.orderActionPrimary}
                        type="button"
                        disabled={Boolean(busyAction)}
                        onClick={() => onRequestCashPayment?.(order)}
                    >
                        Наличными
                    </button>
                    <button
                        className={styles.orderActionPrimary}
                        type="button"
                        disabled={Boolean(busyAction)}
                        onClick={() => runAction(
                            "transfer",
                            () => onUpdatePayment?.(order.orderId, "transfer"),
                            "Оплата переводом отмечена"
                        )}
                    >
                        {busyAction === "transfer" ? "Сохраняем…" : "Переводом"}
                    </button>
                </div>
            )}

            <div className={styles.orderCardActions}>
                {onEditOrder && !isIssued && (
                    <button
                        className={styles.orderActionQuiet}
                        type="button"
                        disabled={Boolean(busyAction) || isEditing}
                        title={editBlockReason || "Открыть заказ в конструкторе для изменения"}
                        onClick={() => runAction("edit", () => onEditOrder(order), "Заказ открыт в конструкторе слева")}
                    >
                        {isEditing ? "Редактируется" : busyAction === "edit" ? "Открываем…" : "Изменить"}
                    </button>
                )}

                {!isReady && (
                    <button
                        className={styles.orderActionStatus}
                        type="button"
                        disabled={Boolean(busyAction)}
                        onClick={() => runAction("ready", () => markOrderReady(order.orderId), "Заказ отмечен готовым")}
                    >
                        {busyAction === "ready" ? "Отмечаем…" : "Готово"}
                    </button>
                )}
                {isReady && !isIssued && (
                    <button
                        className={styles.orderActionIssue}
                        type="button"
                        disabled={Boolean(busyAction)}
                        onClick={() => runAction("issue", () => onIssueOrder?.(order.orderId), "Заказ выдан")}
                    >
                        {busyAction === "issue" ? "Выдаём…" : "Выдать"}
                    </button>
                )}
                {isIssued && <span className={styles.issuedLabel}>Выдан</span>}

                <div className={styles.orderPrintLinks}>
                    <span>Печать:</span>
                    <button
                        type="button"
                        disabled={Boolean(busyAction)}
                        onClick={() => runAction("number", () => onPrintOrderNumber?.(order), "Номер отправлен на печать")}
                    >
                        {busyAction === "number" ? "печатаем…" : "номер"}
                    </button>
                    <button
                        type="button"
                        disabled={Boolean(busyAction)}
                        onClick={() => runAction("details", () => onPrintOrderDetails?.(order, items), "Чек отправлен на печать")}
                    >
                        {busyAction === "details" ? "печатаем…" : "чек"}
                    </button>
                </div>
            </div>

            {message && (
                <div
                    className={message.type === "success" ? styles.actionMessageSuccess : styles.actionMessageError}
                    role="status"
                    aria-live="polite"
                >
                    {message.text}
                </div>
            )}
        </article>
    );
}
