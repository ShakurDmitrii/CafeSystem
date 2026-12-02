const moneyFormatters = new Map();

export function formatMoney(value, {
    style = "currency",
    minimumFractionDigits = 0,
    maximumFractionDigits = 2,
    fallback
} = {}) {
    const key = `${style}-${minimumFractionDigits}-${maximumFractionDigits}`;
    if (!moneyFormatters.has(key)) {
        moneyFormatters.set(key, new Intl.NumberFormat("ru-RU", {
            style,
            currency: "RUB",
            minimumFractionDigits,
            maximumFractionDigits
        }));
    }

    const formatter = moneyFormatters.get(key);
    const amount = Number(value);
    if (fallback !== undefined && !Number.isFinite(amount)) {
        return typeof fallback === "number" ? formatter.format(fallback) : fallback;
    }
    return formatter.format(fallback === undefined ? amount || 0 : amount);
}
