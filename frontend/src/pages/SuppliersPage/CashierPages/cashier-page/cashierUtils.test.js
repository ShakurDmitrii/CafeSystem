import { describeDebt, describeUnpaidOrdersBlock, percentOfAmount } from "./cashierUtils";

const plain = (text) => String(text).replace(/\s/g, " ");

test("regular order has no debt mark", () => {
    expect(describeDebt({ isDebt: false, orderAmount: 500 })).toBeNull();
});

test("open debt shows the outstanding amount", () => {
    expect(plain(describeDebt({
        isDebt: true, debtStatus: "open", debtOriginalAmount: 800, debtRepaidAmount: 0, debtRemainingAmount: 800
    }))).toBe("Долг не погашен: 800 ₽");
});

test("partial debt shows paid and remaining", () => {
    expect(plain(describeDebt({
        isDebt: true, debtStatus: "partial", debtOriginalAmount: 800, debtRepaidAmount: 300, debtRemainingAmount: 500
    }))).toBe("Долг: погашено 300 ₽ из 800 ₽, остаток 500 ₽");
});

test("repaid debt shows the date of the last payment", () => {
    const mark = describeDebt({
        isDebt: true,
        debtStatus: "repaid",
        debtOriginalAmount: 800,
        debtRepaidAmount: 800,
        debtRemainingAmount: 0,
        debtPayments: [
            { amount: 300, paidAt: "2026-09-20T12:00" },
            { amount: 500, paidAt: "2026-10-01T18:30" }
        ]
    });
    expect(mark).toMatch(/^Долг погашен /);
    expect(mark).toContain("2026");
});

test("paid and debt orders do not block closing the shift", () => {
    expect(describeUnpaidOrdersBlock([
        { orderId: 1, paid: true },
        { orderId: 2, paid: false, duty: true }
    ])).toBeNull();
});

test("unpaid orders block closing the shift", () => {
    expect(describeUnpaidOrdersBlock([
        { orderId: 3, paid: false },
        { orderId: 4, paid: true },
        { orderId: 5, paid: false, duty: false }
    ])).toBe("Нельзя закрыть смену: не оплачены заказы № 3, № 5. Примите по ним оплату или отмените их.");
});

test("5% discount is rounded to whole rubles", () => {
    expect(percentOfAmount(2300, 5)).toBe(115);
    expect(percentOfAmount(1290, 5)).toBe(65); // 64.5 -> 65
    expect(percentOfAmount(1234, 5)).toBe(62); // 61.7 -> 62
});

test("percent discount of an empty order is zero", () => {
    expect(percentOfAmount(0, 5)).toBe(0);
    expect(percentOfAmount(-100, 5)).toBe(0);
    expect(percentOfAmount(1000, 0)).toBe(0);
});
