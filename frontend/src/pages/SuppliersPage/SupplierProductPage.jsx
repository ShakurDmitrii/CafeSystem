import {
    useCallback,
    useDeferredValue,
    useEffect,
    useMemo,
    useState
} from "react";
import { useParams, useSearchParams } from "react-router-dom";
import { API_BASE_URL } from "../../auth";
import SupplierAssortmentCatalog from "./supplier-products/SupplierAssortmentCatalog";
import SupplierAssortmentHero from "./supplier-products/SupplierAssortmentHero";
import SupplierProductEditor from "./supplier-products/SupplierProductEditor";
import styles from "./SuppliersProductPage.module.css";
import { describeHttpStatus } from "../../utils/apiError";
import { formatMoney } from "../../utils/formatters";
import { unitLabel } from "../../utils/units";
import { findProductByName, presetForUnit } from "../../components/forms/units";

const API_PRODUCTS = `${API_BASE_URL}/api/product`;
const API_SUPPLIERS = `${API_BASE_URL}/api/supplier`;
const API_UPLOAD = `${API_BASE_URL}/api/v1/files/images`;
const API_CONSUMABLES = `${API_BASE_URL}/api/consumables`;
const API_DISH_CATEGORIES = `${API_BASE_URL}/api/dish-categories`;

const SORT_OPTIONS = new Set(["name_asc", "name_desc", "price_asc", "price_desc"]);

const createEmptyForm = (unit = "kg") => {
    const preset = presetForUnit(unit) ?? presetForUnit("kg");
    return {
        productName: "",
        productPrice: "",
        waste: "",
        isFavorite: false,
        unit: preset.value,
        baseUnit: preset.baseUnit,
        unitFactor: String(preset.unitFactor),
        imageUrl: "",
        itemType: "ingredient",
        consumableBasis: "per_order",
        consumableDefaultQuantity: "1",
        consumableTriggerQuantity: "1",
        consumableDishCategoryId: "",
        consumableActive: true
    };
};

const normalizeProduct = (product) => ({
    ...product,
    productId: Number(product?.productId ?? product?.id ?? 0),
    supplierId: Number(product?.supplierId ?? product?.supplierID ?? 0),
    productName: String(product?.productName ?? "").trim(),
    productPrice: Number(product?.supplierPrice ?? product?.productPrice ?? 0),
    waste: Number(product?.waste ?? 0),
    isFavorite: Boolean(product?.isFavorite),
    unit: product?.supplierUnit || product?.unit || product?.baseUnit || "g",
    baseUnit: product?.baseUnit || product?.unit || "g",
    unitFactor: Number(product?.supplierUnitFactor ?? product?.unitFactor ?? 1),
    averageStockPrice: product?.averageStockPrice,
    imageUrl: product?.imageUrl ?? "",
    itemType: product?.itemType || "ingredient",
    consumableBasis: product?.consumableBasis || "per_order",
    consumableDefaultQuantity: product?.consumableDefaultQuantity ?? 1,
    consumableTriggerQuantity: product?.consumableTriggerQuantity ?? 1,
    consumableDishCategoryId: product?.consumableDishCategoryId ?? "",
    consumableActive: product?.consumableActive ?? true
});

const normalizeSupplier = (supplier, fallbackId) => ({
    id: Number(
        supplier?.supplierID
        ?? supplier?.supplierId
        ?? supplier?.id
        ?? fallbackId
    ),
    name: String(
        supplier?.supplierName
        ?? supplier?.name
        ?? `Поставщик #${fallbackId}`
    ).trim(),
    communication: String(supplier?.communication ?? "").trim()
});

const parseJsonSafe = (raw) => {
    if (!raw) return null;
    try {
        return JSON.parse(raw);
    } catch {
        return null;
    }
};

const getResponseMessage = (raw, fallback) => {
    const data = parseJsonSafe(raw);
    return data?.message || data?.detail || raw || fallback;
};

const formatNumber = (value, maximumFractionDigits = 4) => {
    const number = Number(value);
    if (!Number.isFinite(number)) return "0";
    return number.toLocaleString("ru-RU", {
        minimumFractionDigits: 0,
        maximumFractionDigits
    });
};

const formatSupplierPrice = (value) => {
    const number = Number(value);
    const maximumFractionDigits = Math.abs(number) > 0 && Math.abs(number) < 1 ? 4 : 2;
    return formatMoney(number, { style: "decimal", maximumFractionDigits, fallback: "—" });
};

export default function SupplierProductPage() {
    const { id } = useParams();
    const supplierId = Number(id);
    const [searchParams, setSearchParams] = useSearchParams();

    const [supplier, setSupplier] = useState(() => (
        normalizeSupplier(null, supplierId)
    ));
    const [products, setProducts] = useState([]);
    const [dishCategories, setDishCategories] = useState([]);
    const [catalog, setCatalog] = useState([]);
    const [loading, setLoading] = useState(true);
    const [pageError, setPageError] = useState("");
    const [statusMessage, setStatusMessage] = useState("");

    const [form, setForm] = useState(createEmptyForm);
    const [editingProductId, setEditingProductId] = useState(null);
    const [formError, setFormError] = useState("");
    const [saving, setSaving] = useState(false);
    const [uploadingImage, setUploadingImage] = useState(false);
    const [focusKey, setFocusKey] = useState(0);

    const search = searchParams.get("q") ?? "";
    const requestedSort = searchParams.get("sort") ?? "name_asc";
    const sortBy = SORT_OPTIONS.has(requestedSort) ? requestedSort : "name_asc";
    const favoritesOnly = searchParams.get("favorites") === "1";
    const deferredSearch = useDeferredValue(search.trim().toLocaleLowerCase("ru"));

    const loadData = useCallback(async () => {
        if (!Number.isFinite(supplierId) || supplierId <= 0) {
            setPageError("Некорректный номер поставщика. Вернитесь к списку и выберите карточку.");
            setLoading(false);
            return;
        }

        setLoading(true);
        setPageError("");

        try {
            const [productsResponse, supplierResponse, catalogResponse, consumablesResponse, categoriesResponse] = await Promise.all([
                fetch(`${API_PRODUCTS}/supplier/${supplierId}`),
                fetch(`${API_SUPPLIERS}/${supplierId}`),
                fetch(API_PRODUCTS).catch(() => null),
                fetch(API_CONSUMABLES).catch(() => null),
                fetch(API_DISH_CATEGORIES).catch(() => null)
            ]);
            const [productsRaw, supplierRaw, catalogRaw] = await Promise.all([
                productsResponse.text(),
                supplierResponse.text(),
                catalogResponse?.ok ? catalogResponse.text() : Promise.resolve("")
            ]);

            if (!productsResponse.ok) {
                throw new Error(
                    getResponseMessage(
                        productsRaw,
                        `Не удалось загрузить ассортимент: ${describeHttpStatus(productsResponse.status)}.`
                    )
                );
            }
            if (!supplierResponse.ok) {
                throw new Error(
                    getResponseMessage(
                        supplierRaw,
                        `Не удалось загрузить поставщика: ${describeHttpStatus(supplierResponse.status)}.`
                    )
                );
            }

            const productsData = parseJsonSafe(productsRaw);
            const supplierData = parseJsonSafe(supplierRaw);
            const [consumablesData, categoriesData] = await Promise.all([
                consumablesResponse?.ok ? consumablesResponse.json().catch(() => []) : [],
                categoriesResponse?.ok ? categoriesResponse.json().catch(() => []) : []
            ]);
            const rulesByProduct = new Map((Array.isArray(consumablesData) ? consumablesData : []).map((rule) => [
                Number(rule.productId),
                {
                    consumableBasis: rule.basis,
                    consumableDefaultQuantity: rule.defaultQuantity,
                    consumableTriggerQuantity: rule.triggerQuantity,
                    consumableDishCategoryId: rule.dishCategoryId,
                    consumableActive: rule.active
                }
            ]));
            setProducts(
                Array.isArray(productsData)
                    ? productsData
                        .map((product) => normalizeProduct({
                            ...product,
                            ...(rulesByProduct.get(Number(product?.productId ?? product?.id)) ?? {})
                        }))
                        .filter((product) => product.productId > 0)
                    : []
            );
            setDishCategories(Array.isArray(categoriesData) ? categoriesData : []);
            setSupplier(normalizeSupplier(supplierData, supplierId));
            // Общий каталог нужен только для подсказки о дубле; без него форма работает как раньше.
            const catalogData = parseJsonSafe(catalogRaw);
            setCatalog(
                Array.isArray(catalogData)
                    ? catalogData.map(normalizeProduct).filter((product) => product.productId > 0)
                    : []
            );
        } catch (error) {
            console.error("Ошибка загрузки ассортимента поставщика:", error);
            setPageError(
                error.message
                || "Не удалось загрузить ассортимент. Проверьте соединение и повторите попытку."
            );
            setProducts([]);
        } finally {
            setLoading(false);
        }
    }, [supplierId]);

    useEffect(() => {
        loadData();
    }, [loadData]);

    const filteredProducts = useMemo(() => {
        let result = products.filter((product) => {
            if (favoritesOnly && !product.isFavorite) return false;
            if (!deferredSearch) return true;
            return product.productName.toLocaleLowerCase("ru").includes(deferredSearch);
        });

        result = [...result].sort((first, second) => {
            const firstName = first.productName.toLocaleLowerCase("ru");
            const secondName = second.productName.toLocaleLowerCase("ru");
            if (sortBy === "name_asc") return firstName.localeCompare(secondName, "ru");
            if (sortBy === "name_desc") return secondName.localeCompare(firstName, "ru");
            if (sortBy === "price_asc") return first.productPrice - second.productPrice;
            return second.productPrice - first.productPrice;
        });

        return result;
    }, [deferredSearch, favoritesOnly, products, sortBy]);

    const rows = useMemo(() => filteredProducts.map((product) => {
        const factor = Number.isFinite(product.unitFactor) && product.unitFactor > 0
            ? product.unitFactor
            : 1;
        const calculatedBasePrice = product.productPrice / factor;
        const stockPrice = Number(product.averageStockPrice);
        const hasStockPrice = Number.isFinite(stockPrice) && stockPrice > 0;

        return {
            id: product.productId,
            name: product.productName || `Продукт #${product.productId}`,
            initial: (product.productName || "П").slice(0, 1).toLocaleUpperCase("ru"),
            imageUrl: product.imageUrl,
            favorite: product.isFavorite,
            purchasePriceLabel: `${formatSupplierPrice(product.productPrice)} ₽/${unitLabel(product.unit)}`,
            basePriceLabel: `${formatSupplierPrice(hasStockPrice ? stockPrice : calculatedBasePrice)} ₽/${unitLabel(product.baseUnit)}`,
            hasStockPrice,
            conversionLabel: factor === 1 && product.unit === product.baseUnit
                ? `Учёт в ${unitLabel(product.baseUnit)}`
                : `1 ${unitLabel(product.unit)} = ${formatNumber(factor)} ${unitLabel(product.baseUnit)}`,
            wasteLabel: `${formatNumber(product.waste, 2)}%`,
            source: product
        };
    }), [filteredProducts]);

    const basePricePreview = useMemo(() => {
        const price = Number(form.productPrice);
        const factor = Number(form.unitFactor);
        if (!Number.isFinite(price) || price < 0 || !Number.isFinite(factor) || factor <= 0) {
            return `0 ₽ за 1 ${unitLabel(form.baseUnit)}`;
        }
        return `${formatSupplierPrice(price / factor)} ₽ за 1 ${unitLabel(form.baseUnit)}`;
    }, [form.baseUnit, form.productPrice, form.unitFactor]);

    const updateSearchParam = (key, value, defaultValue = "") => {
        setSearchParams((current) => {
            const next = new URLSearchParams(current);
            if (!value || value === defaultValue) next.delete(key);
            else next.set(key, String(value));
            return next;
        }, { replace: true });
    };

    const handleChange = (field, value) => {
        const preset = field === "unit" ? presetForUnit(value) : null;
        if (preset && editingProductId != null && preset.baseUnit !== form.baseUnit) {
            // Предложение поставщика пересчитывается в учётную единицу карточки, её здесь не поменять.
            setFormError(`Продукт учитывается в ${unitLabel(form.baseUnit)} — выберите подходящую единицу.`);
            return;
        }
        setFormError("");
        setForm((current) => {
            if (field === "customUnit") {
                return { ...current, unit: String(value).trimStart() };
            }
            const preset = field === "unit" ? presetForUnit(value) : null;
            if (preset) {
                return {
                    ...current,
                    unit: value,
                    baseUnit: preset.baseUnit,
                    unitFactor: String(preset.unitFactor)
                };
            }
            return { ...current, [field]: value };
        });
    };

    const resetEditor = () => {
        setForm(createEmptyForm());
        setEditingProductId(null);
        setFormError("");
    };

    const handleUploadImage = async (file) => {
        if (!file) return;
        setUploadingImage(true);
        setFormError("");

        try {
            const body = new FormData();
            body.append("file", file);
            body.append("folder", "products");

            const response = await fetch(API_UPLOAD, { method: "POST", body });
            const raw = await response.text();
            if (!response.ok) {
                throw new Error(
                    getResponseMessage(raw, "Не удалось загрузить изображение.")
                );
            }

            const data = parseJsonSafe(raw);
            handleChange("imageUrl", data?.url || "");
        } catch (error) {
            console.error("Ошибка загрузки изображения:", error);
            setFormError(error.message || "Не удалось загрузить изображение.");
        } finally {
            setUploadingImage(false);
        }
    };

    const handleSubmit = async (event) => {
        event.preventDefault();
        const productName = form.productName.trim();
        const productPrice = Number(form.productPrice);
        const waste = form.waste === "" ? 0 : Number(form.waste);
        const unitFactor = Number(form.unitFactor);
        const unit = form.unit.trim().toLowerCase();

        if (!productName) {
            setFormError("Введите название продукта.");
            return;
        }
        if (!Number.isFinite(productPrice) || productPrice < 0) {
            setFormError("Укажите корректную закупочную цену.");
            return;
        }
        if (!Number.isFinite(waste) || waste < 0 || waste > 100) {
            setFormError("Отход должен быть от 0 до 100%.");
            return;
        }
        if (!unit) {
            setFormError("Укажите единицу закупки.");
            return;
        }
        if (!Number.isFinite(unitFactor) || unitFactor <= 0) {
            setFormError("Коэффициент пересчёта должен быть больше 0.");
            return;
        }

        const editing = editingProductId != null;
        // Такое название уже есть в общем каталоге: сервер не создаёт дубль,
        // а добавляет этого поставщика к существующей карточке.
        const existingInCatalog = editing ? null : findProductByName(catalog, productName);
        if (existingInCatalog && existingInCatalog.baseUnit !== form.baseUnit) {
            setFormError(
                `«${existingInCatalog.productName}» учитывается в ${unitLabel(existingInCatalog.baseUnit)} — выберите подходящую единицу закупки.`
            );
            return;
        }

        setSaving(true);
        setFormError("");
        setStatusMessage("");

        try {
            const response = await fetch(
                editing ? `${API_PRODUCTS}/${editingProductId}` : API_PRODUCTS,
                {
                    method: editing ? "PUT" : "POST",
                    headers: { "Content-Type": "application/json" },
                    body: JSON.stringify({
                        supplierId,
                        productName,
                        waste,
                        isFavorite: Boolean(form.isFavorite),
                        imageUrl: form.imageUrl || null,
                        itemType: form.itemType,
                        consumableBasis: form.consumableBasis,
                        consumableDefaultQuantity: Number(form.consumableDefaultQuantity || 0),
                        consumableTriggerQuantity: Number(form.consumableTriggerQuantity || 1),
                        consumableDishCategoryId: form.consumableDishCategoryId
                            ? Number(form.consumableDishCategoryId)
                            : null,
                        consumableActive: Boolean(form.consumableActive),
                        ...(editing
                            ? {
                                supplierPrice: productPrice,
                                supplierUnit: unit,
                                supplierUnitFactor: unitFactor
                            }
                            : {
                                productPrice,
                                supplierPrice: productPrice,
                                unit,
                                baseUnit: form.baseUnit,
                                unitFactor,
                                supplierUnit: unit,
                                supplierUnitFactor: unitFactor
                            })
                    })
                }
            );
            const raw = await response.text();
            if (!response.ok) {
                throw new Error(
                    getResponseMessage(raw, "Не удалось сохранить продукт.")
                );
            }

            if (editing) {
                resetEditor();
            } else {
                // Следующую позицию обычно покупают в тех же единицах: оставляем их и возвращаем фокус в название.
                setForm(presetForUnit(unit) ? createEmptyForm(unit) : createEmptyForm());
                setFocusKey((key) => key + 1);
            }
            await loadData();
            setStatusMessage(
                editing
                    ? `Карточка «${productName}» обновлена.`
                    : existingInCatalog
                        ? `«${existingInCatalog.productName}» уже была в каталоге — поставщик добавлен к ней.`
                        : `Продукт «${productName}» добавлен в ассортимент.`
            );
        } catch (error) {
            console.error("Ошибка сохранения продукта:", error);
            setFormError(error.message || "Не удалось сохранить продукт.");
        } finally {
            setSaving(false);
        }
    };

    const startEditing = (product) => {
        setEditingProductId(product.productId);
        setForm({
            productName: product.productName,
            productPrice: String(product.productPrice),
            waste: String(product.waste),
            isFavorite: product.isFavorite,
            unit: product.unit,
            baseUnit: product.baseUnit,
            unitFactor: String(product.unitFactor),
            imageUrl: product.imageUrl,
            itemType: product.itemType,
            consumableBasis: product.consumableBasis,
            consumableDefaultQuantity: String(product.consumableDefaultQuantity),
            consumableTriggerQuantity: String(product.consumableTriggerQuantity),
            consumableDishCategoryId: product.consumableDishCategoryId ?? "",
            consumableActive: product.consumableActive
        });
        setFormError("");
        setStatusMessage("");
        document.getElementById("supplier-product-editor")?.scrollIntoView();
    };

    return (
        <div className={styles.page}>
            <SupplierAssortmentHero
                supplier={supplier}
                productCount={products.length}
                favoriteCount={products.filter((product) => product.isFavorite).length}
            />

            {statusMessage ? (
                <div className={styles.statusMessage} role="status" aria-live="polite">
                    <span>{statusMessage}</span>
                    <button
                        type="button"
                        onClick={() => setStatusMessage("")}
                        aria-label="Скрыть сообщение"
                    >
                        Закрыть
                    </button>
                </div>
            ) : null}

            <div className={styles.workspaceGrid}>
                <SupplierProductEditor
                    supplierName={supplier.name}
                    form={form}
                    dishCategories={dishCategories}
                    supplierProducts={products}
                    catalog={catalog}
                    focusKey={focusKey}
                    onEditExisting={startEditing}
                    editingProductId={editingProductId}
                    saving={saving}
                    uploadingImage={uploadingImage}
                    error={formError}
                    basePricePreview={basePricePreview}
                    onChange={handleChange}
                    onSubmit={handleSubmit}
                    onCancel={resetEditor}
                    onUploadImage={handleUploadImage}
                />

                <SupplierAssortmentCatalog
                    rows={rows}
                    total={products.length}
                    search={search}
                    sortBy={sortBy}
                    favoritesOnly={favoritesOnly}
                    loading={loading}
                    error={pageError}
                    onSearchChange={(value) => updateSearchParam("q", value)}
                    onSortChange={(value) => updateSearchParam("sort", value, "name_asc")}
                    onFavoritesChange={(checked) => (
                        updateSearchParam("favorites", checked ? "1" : "")
                    )}
                    onRetry={loadData}
                    onEdit={startEditing}
                    onClearFilters={() => setSearchParams({}, { replace: true })}
                />
            </div>
        </div>
    );
}
