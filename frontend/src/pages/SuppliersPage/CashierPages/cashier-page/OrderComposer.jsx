import styles from "../CashierPage.module.css";
import { formatMoney, formatReadyAt, getInitials, toDateInputValue } from "./cashierUtils";
import { unitLabel } from "../../../../utils/units";

function ReadinessField({
    readyMode,
    readyDate,
    readyTime,
    preparationTime,
    onReadyModeChange,
    onReadyDateChange,
    onReadyTimeChange,
    onPreparationTimeChange
}) {
    const today = toDateInputValue();
    const readyLabel = readyTime ? formatReadyAt(`${readyDate || today}T${readyTime}:00`) : "";
    return (
        <div className={`${styles.wideField} ${styles.readinessField}`}>
            <span className={styles.readinessTitle}>Когда приготовить</span>
            <div className={styles.readinessModes} role="radiogroup" aria-label="Режим готовности">
                <label className={readyMode === "minutes" ? styles.optionActive : ""}>
                    <input
                        type="radio"
                        name="readyMode"
                        checked={readyMode === "minutes"}
                        onChange={() => onReadyModeChange?.("minutes")}
                    />
                    Через N минут
                </label>
                <label className={readyMode === "at" ? styles.optionActive : ""}>
                    <input
                        type="radio"
                        name="readyMode"
                        checked={readyMode === "at"}
                        onChange={() => onReadyModeChange?.("at")}
                    />
                    К времени
                </label>
            </div>
            {readyMode === "at" ? (
                <div className={styles.readinessInputs}>
                    <label htmlFor="ready-time">
                        Готов к
                        <input
                            id="ready-time"
                            name="readyTime"
                            type="time"
                            step="300"
                            value={readyTime}
                            onChange={(event) => onReadyTimeChange?.(event.target.value)}
                        />
                    </label>
                    <label htmlFor="ready-date">
                        Дата
                        <input
                            id="ready-date"
                            name="readyDate"
                            type="date"
                            min={today}
                            value={readyDate || today}
                            onChange={(event) => onReadyDateChange?.(event.target.value)}
                        />
                    </label>
                    {readyLabel && <small>Кухня увидит: «к {readyLabel}»</small>}
                </div>
            ) : (
                <div className={styles.readinessInputs}>
                    <label htmlFor="preparation-time">
                        Готовить, минут
                        <input
                            id="preparation-time"
                            name="preparationTime"
                            type="number"
                            min="1"
                            max="600"
                            inputMode="numeric"
                            value={preparationTime}
                            onChange={(event) => onPreparationTimeChange(event.target.value)}
                        />
                    </label>
                </div>
            )}
        </div>
    );
}

export default function OrderComposer({
    selectedClient,
    clientSearch,
    filteredClients,
    items,
    orderType,
    deliveryCost,
    deliveryPhone,
    deliveryAddress,
    paymentType,
    isDebt,
    showDatePicker,
    debtPaymentDate,
    preparationTime,
    readyMode = "minutes",
    readyDate,
    readyTime,
    editingOrderId = null,
    editBusy = false,
    creatingOrder = false,
    personCount,
    consumables,
    consumablesLoading,
    consumableSurchargeTotal,
    itemsTotal,
    total,
    discountAmount,
    appliedDiscount,
    discountPercent = null,
    onDiscountChange,
    onDiscountPercentToggle,
    isLoading,
    requiresContactDetails,
    effectivePhone,
    effectiveAddress,
    onClientSearch,
    onSelectClient,
    onClearClient,
    onCreateClient,
    onOpenClientPicker,
    onQuantityChange,
    onRemoveItem,
    onOpenDishPicker,
    onOrderTypeChange,
    onDeliveryCostChange,
    onDeliveryPhoneChange,
    onDeliveryAddressChange,
    onPaymentTypeChange,
    onDebtChange,
    onDebtDateChange,
    onPreparationTimeChange,
    onReadyModeChange,
    onReadyDateChange,
    onReadyTimeChange,
    onSaveEdit,
    onCancelEdit,
    onPersonCountChange,
    onConsumableChange,
    onConsumableReset,
    onCreateOrder
}) {
    const isEditing = editingOrderId != null;
    const paymentMissing = !paymentType && !isDebt;
    return (
        <section className={`${styles.orderComposer} ${isEditing ? styles.orderComposerEditing : ""}`}>
            <div className={styles.sectionHeading}>
                <div>
                    <p className={styles.kicker}>{isEditing ? "Редактирование" : "Новый чек"}</p>
                    <h2>{isEditing ? `Заказ #${editingOrderId}` : "Собрать заказ"}</h2>
                </div>
                <span>{items.reduce((sum, item) => sum + Number(item.qty || 1), 0)}</span>
            </div>

            <div className={styles.composerBlock}>
                <div className={styles.blockHeading}>
                    <h3>Гость</h3>
                    {!selectedClient && (
                        <button type="button" onClick={onOpenClientPicker}>Из списка</button>
                    )}
                </div>

                {selectedClient ? (
                    <div className={styles.selectedClient}>
                        <span className={styles.clientInitials} aria-hidden="true">
                            {getInitials(selectedClient.fullName)}
                        </span>
                        <div>
                            <strong>{selectedClient.fullName}</strong>
                            <span>{selectedClient.number || `Гость #${selectedClient.clientId}`}</span>
                        </div>
                        <button type="button" onClick={onClearClient} aria-label="Убрать гостя из заказа">×</button>
                    </div>
                ) : (
                    <div className={styles.clientSearch}>
                        <label htmlFor="cashier-client-search">Поиск по имени или телефону</label>
                        <input
                            id="cashier-client-search"
                            name="clientSearch"
                            type="search"
                            autoComplete="off"
                            value={clientSearch}
                            onChange={(event) => onClientSearch(event.target.value)}
                            placeholder="Например, Анна или +7 900…"
                            disabled={isLoading}
                        />
                        {clientSearch.trim() && (
                            <div className={styles.clientResults}>
                                {filteredClients.length === 0 ? (
                                    <div className={styles.noResults}>
                                        <span>Гость не найден.</span>
                                        <button type="button" onClick={onCreateClient}>Создать карточку</button>
                                    </div>
                                ) : (
                                    filteredClients.slice(0, 8).map((client) => (
                                        <button
                                            key={client.clientId}
                                            type="button"
                                            className={styles.clientOption}
                                            onClick={() => onSelectClient(client)}
                                        >
                                            <span>
                                                <strong>{client.fullName}</strong>
                                                <small>{client.number || `Гость #${client.clientId}`}</small>
                                            </span>
                                            <span aria-hidden="true">→</span>
                                        </button>
                                    ))
                                )}
                            </div>
                        )}
                        <button className={styles.textButton} type="button" onClick={onCreateClient}>
                            + Новый гость
                        </button>
                    </div>
                )}
            </div>

            <div className={styles.composerBlock}>
                <div className={styles.blockHeading}>
                    <h3>Позиции</h3>
                </div>
                {items.length === 0 ? null : (
                    <div className={styles.orderLines}>
                        {items.map((item, index) => (
                            <div key={`${item.itemType || "dish"}-${item.dishId || item.setId || index}-${index}`} className={styles.orderLine}>
                                <div className={styles.orderLineCopy}>
                                    <span>{item.itemType === "set" ? "Набор" : "Блюдо"}</span>
                                    <strong>{item.dishName || item.name || item.setName || "Позиция"}</strong>
                                </div>
                                <div className={styles.qtyControls} aria-label={`Количество: ${item.dishName || "позиция"}`}>
                                    <button type="button" onClick={() => onQuantityChange(index, -1)} aria-label="Уменьшить количество">−</button>
                                    <span>{item.qty || 1}</span>
                                    <button type="button" onClick={() => onQuantityChange(index, 1)} aria-label="Увеличить количество">+</button>
                                </div>
                                <strong className={styles.lineAmount}>
                                    {formatMoney(Number(item.qty || 1) * Number(item.price || 0))}
                                </strong>
                                <button
                                    className={styles.removeLine}
                                    type="button"
                                    onClick={() => onRemoveItem(index)}
                                    aria-label={`Удалить ${item.dishName || "позицию"}`}
                                >
                                    ×
                                </button>
                            </div>
                        ))}
                    </div>
                )}
                <button
                    className={items.length === 0 ? styles.addDishesButton : styles.addMoreDishesButton}
                    type="button"
                    onClick={onOpenDishPicker}
                    disabled={isLoading}
                >
                    {items.length === 0 ? "+ Добавить блюда из меню" : "+ Добавить ещё"}
                </button>
            </div>

            <div className={styles.composerBlock}>
                <div className={styles.blockHeading}>
                    <div>
                        <h3>Комплектация</h3>
                        <small>Количество можно изменить, доплату сотрудник указывает вручную.</small>
                    </div>
                    <label className={styles.personCountField} htmlFor="order-person-count">
                        <span>Персон</span>
                        <input
                            id="order-person-count"
                            type="number"
                            min="1"
                            max="1000"
                            value={personCount}
                            onChange={(event) => onPersonCountChange(event.target.value)}
                        />
                    </label>
                </div>

                {consumablesLoading ? (
                    <div className={styles.compactEmpty}>Пересчитываем комплектацию…</div>
                ) : consumables.length === 0 ? (
                    <div className={styles.compactEmpty}>Для заказа пока не настроены расходники.</div>
                ) : (
                    <div className={styles.consumableLines}>
                        {consumables.map((item) => (
                            <div className={styles.consumableLine} key={item.productId}>
                                <div className={styles.consumableIdentity}>
                                    <span>{item.itemType === "packaging" ? "Упаковка" : "Расходник"}</span>
                                    <strong>{item.productName}</strong>
                                    <small>
                                        По умолчанию: {Number(item.suggestedQuantity || 0).toLocaleString("ru-RU")} {unitLabel(item.baseUnit)}
                                    </small>
                                </div>
                                <label>
                                    <span>Положить, {unitLabel(item.baseUnit)}</span>
                                    <input
                                        type="number"
                                        min="0"
                                        step="0.001"
                                        value={item.actualQuantity ?? 0}
                                        onChange={(event) => onConsumableChange(item.productId, "actualQuantity", event.target.value)}
                                    />
                                </label>
                                <label>
                                    <span>Доплата, ₽</span>
                                    <input
                                        type="number"
                                        min="0"
                                        step="1"
                                        value={item.surchargeAmount ?? 0}
                                        onChange={(event) => onConsumableChange(item.productId, "surchargeAmount", event.target.value)}
                                    />
                                </label>
                                <button
                                    type="button"
                                    className={styles.consumableReset}
                                    onClick={() => onConsumableReset(item.productId)}
                                >
                                    По умолчанию
                                </button>
                            </div>
                        ))}
                    </div>
                )}
            </div>

            <fieldset className={styles.fulfilmentFieldset}>
                <legend>Получение заказа</legend>
                <label className={orderType ? "" : styles.optionActive}>
                    <input
                        type="radio"
                        name="orderType"
                        checked={!orderType}
                        onChange={() => onOrderTypeChange(false)}
                    />
                    В заведении
                </label>
                <label className={orderType ? styles.optionActive : ""}>
                    <input
                        type="radio"
                        name="orderType"
                        checked={orderType}
                        onChange={() => onOrderTypeChange(true)}
                    />
                    Доставка
                </label>
            </fieldset>

            {orderType && (
                <div className={styles.deliveryFields}>
                    <label htmlFor="delivery-cost">
                        Стоимость доставки
                        <span className={styles.inputWithUnit}>
                            <input
                                id="delivery-cost"
                                name="deliveryCost"
                                type="number"
                                min="0"
                                step="10"
                                inputMode="decimal"
                                value={deliveryCost}
                                onChange={(event) => onDeliveryCostChange(event.target.value)}
                            />
                            <span>₽</span>
                        </span>
                    </label>
                    <label htmlFor="delivery-phone">
                        Телефон
                        <input
                            id="delivery-phone"
                            name="deliveryPhone"
                            type="tel"
                            inputMode="tel"
                            autoComplete="tel"
                            value={deliveryPhone}
                            onChange={(event) => onDeliveryPhoneChange(event.target.value)}
                            placeholder="+7 900 000-00-00"
                        />
                    </label>
                    <label className={styles.wideField} htmlFor="delivery-address">
                        Адрес
                        <input
                            id="delivery-address"
                            name="deliveryAddress"
                            type="text"
                            autoComplete="street-address"
                            value={deliveryAddress}
                            onChange={(event) => onDeliveryAddressChange(event.target.value)}
                            placeholder="Улица, дом, квартира…"
                        />
                    </label>
                </div>
            )}

            {isEditing ? (
                <div className={styles.editPaymentNote}>
                    Оплата при редактировании не меняется. Принять оплату можно на карточке заказа после сохранения.
                </div>
            ) : (
            <fieldset className={`${styles.paymentFieldset} ${paymentMissing && items.length > 0 ? styles.paymentFieldsetRequired : ""}`}>
                <legend>Оплата{paymentMissing ? " — выберите способ" : ""}</legend>
                {[
                    ["cash", "Наличные"],
                    ["transfer", "Перевод"],
                    ["unpaid", "Не оплачено"]
                ].map(([value, label]) => (
                    <label key={value} className={paymentType === value ? styles.optionActive : ""}>
                        <input
                            type="radio"
                            name="paymentType"
                            value={value}
                            checked={paymentType === value}
                            onChange={() => onPaymentTypeChange(value)}
                        />
                        {label}
                    </label>
                ))}
            </fieldset>
            )}

            <div className={styles.orderSettings}>
                {!isEditing && (
                <label className={styles.debtToggle}>
                    <input
                        name="isDebt"
                        type="checkbox"
                        checked={isDebt}
                        onChange={onDebtChange}
                        disabled={!selectedClient || isLoading}
                    />
                    <span>
                        <strong>Записать в долг</strong>
                        <small>{selectedClient ? "Сохранится в профиле гостя." : "Сначала выберите гостя."}</small>
                    </span>
                </label>
                )}
                <ReadinessField
                    readyMode={readyMode}
                    readyDate={readyDate}
                    readyTime={readyTime}
                    preparationTime={preparationTime}
                    onReadyModeChange={onReadyModeChange}
                    onReadyDateChange={onReadyDateChange}
                    onReadyTimeChange={onReadyTimeChange}
                    onPreparationTimeChange={onPreparationTimeChange}
                />
                {!isEditing && showDatePicker && isDebt && selectedClient && (
                    <label className={styles.wideField} htmlFor="debt-payment-date">
                        Обещанная дата оплаты
                        <input
                            id="debt-payment-date"
                            name="debtPaymentDate"
                            type="date"
                            value={debtPaymentDate}
                            min={new Date().toISOString().split("T")[0]}
                            onChange={(event) => onDebtDateChange(event.target.value)}
                        />
                    </label>
                )}
            </div>

            <div className={styles.deliveryFields}>
                <label htmlFor="order-discount">
                    {discountPercent ? `Скидка ${discountPercent}% (без доставки)` : "Скидка"}
                    <span className={styles.discountRow}>
                        <span className={styles.inputWithUnit}>
                            <input
                                id="order-discount"
                                name="discountAmount"
                                type="number"
                                min="0"
                                step="10"
                                inputMode="decimal"
                                value={discountAmount}
                                onChange={(event) => onDiscountChange(event.target.value)}
                            />
                            <span>₽</span>
                        </span>
                        {onDiscountPercentToggle ? (
                            <button
                                type="button"
                                className={`${styles.discountPresetButton} ${discountPercent === 5 ? styles.discountPresetActive : ""}`}
                                aria-pressed={discountPercent === 5}
                                title={discountPercent === 5 ? "Убрать скидку 5%" : "Скидка 5% от суммы заказа без доставки"}
                                onClick={() => onDiscountPercentToggle(5)}
                            >
                                5%
                            </button>
                        ) : null}
                    </span>
                </label>
            </div>

            <div className={styles.receiptTotal}>
                <div>
                    <span>Позиции</span>
                    <strong>{formatMoney(itemsTotal)}</strong>
                </div>
                {orderType && (
                    <div>
                        <span>Доставка</span>
                        <strong>{formatMoney(deliveryCost)}</strong>
                    </div>
                )}
                {Number(consumableSurchargeTotal || 0) > 0 ? (
                    <div>
                        <span>Доплаты</span>
                        <strong>{formatMoney(consumableSurchargeTotal)}</strong>
                    </div>
                ) : null}
                {Number(appliedDiscount || 0) > 0 ? (
                    <div>
                        <span>Скидка</span>
                        <strong>−{formatMoney(appliedDiscount)}</strong>
                    </div>
                ) : null}
                <div className={styles.grandTotal}>
                    <span>Итого</span>
                    <strong>{formatMoney(total)}</strong>
                </div>
            </div>

            <button
                className={styles.createOrderButton}
                type="button"
                onClick={isEditing ? onSaveEdit : onCreateOrder}
                disabled={
                    items.length === 0 ||
                    isLoading ||
                    editBusy ||
                    creatingOrder ||
                    consumablesLoading ||
                    paymentMissing ||
                    (requiresContactDetails && (!effectivePhone || !effectiveAddress))
                }
            >
                {isEditing
                    ? (editBusy ? "Сохраняем…" : `Сохранить изменения #${editingOrderId}`)
                    : (creatingOrder ? "Отправляем…" : "Отправить заказ на кухню")}
            </button>
            {items.length > 0 && paymentMissing && !isEditing && (
                <p className={styles.composerHint}>Выберите способ оплаты, чтобы отправить заказ.</p>
            )}
            {isEditing && (
                <button className={styles.cancelEditButton} type="button" onClick={onCancelEdit} disabled={editBusy}>
                    Отменить редактирование
                </button>
            )}
        </section>
    );
}
