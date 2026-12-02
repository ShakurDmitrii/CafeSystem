import { formatMoney } from "./formatters";

test("formats ruble amounts with up to two decimals by default", () => {
    expect(formatMoney(2500)).toBe("2\u00a0500\u00a0₽");
    expect(formatMoney("2500.5")).toBe("2\u00a0500,5\u00a0₽");
    expect(formatMoney(undefined)).toBe("0\u00a0₽");
});

test("supports fixed decimals and a formatted fallback for consignment totals", () => {
    const options = { minimumFractionDigits: 2, fallback: 0 };
    expect(formatMoney(2500, options)).toBe("2\u00a0500,00\u00a0₽");
    expect(formatMoney(Infinity, options)).toBe("0,00\u00a0₽");
});

test("preserves fractional unit prices and a text fallback", () => {
    expect(formatMoney(12.345, {
        style: "decimal",
        maximumFractionDigits: 3,
        fallback: 0
    })).toBe("12,345");

    const options = { style: "decimal", maximumFractionDigits: 4, fallback: "—" };
    expect(formatMoney(0.1234, options)).toBe("0,1234");
    expect(formatMoney("invalid", options)).toBe("—");
});
