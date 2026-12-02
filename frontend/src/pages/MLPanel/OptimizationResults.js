import {
    ExperimentOutlined,
    PlusOutlined,
    RocketOutlined,
    SafetyCertificateOutlined
} from '@ant-design/icons';
import React, { useEffect, useMemo, useState } from 'react';
import { ApiClient } from './api';
import { formatCurrency, formatNumber, formatPercent, formatTime } from './formatters';
import styles from './mlStyles.module.css';

const OPT_CACHE_KEY = 'ml.optimization.cache.v2';
const DEFAULT_CONSTRAINTS = {
    minIngredients: 3,
    maxIngredients: 6,
    maxCost: 350,
    sellingPrice: '',
    totalWeightGrams: 140,
    mustInclude: ['рис', 'лосось'],
    exclude: [],
    minProfitMargin: 0.3,
    numResults: 3
};

function readCachedOptimization() {
    try {
        const cached = JSON.parse(localStorage.getItem(OPT_CACHE_KEY));
        return cached?.results ? cached : null;
    } catch {
        return null;
    }
}

function getScore(roll) {
    if (roll.score == null) return null;
    const value = Number(roll.score);
    if (!Number.isFinite(value)) return null;
    return value > 1 ? Math.min(value / 100, 1) : Math.min(value, 1);
}

function toConstraintInputs(source = DEFAULT_CONSTRAINTS) {
    const margin = Number(source.minProfitMargin);
    return {
        sellingPrice: source.sellingPrice === '' || source.sellingPrice == null ? '' : String(source.sellingPrice),
        totalWeightGrams: source.totalWeightGrams == null
            ? String(DEFAULT_CONSTRAINTS.totalWeightGrams)
            : String(source.totalWeightGrams),
        minIngredients: source.minIngredients == null
            ? String(DEFAULT_CONSTRAINTS.minIngredients)
            : String(source.minIngredients),
        maxIngredients: source.maxIngredients == null
            ? String(DEFAULT_CONSTRAINTS.maxIngredients)
            : String(source.maxIngredients),
        maxCost: source.maxCost == null
            ? String(DEFAULT_CONSTRAINTS.maxCost)
            : String(source.maxCost),
        minProfitMarginPercent: Number.isFinite(margin)
            ? String(Math.round(margin * 100))
            : String(Math.round(DEFAULT_CONSTRAINTS.minProfitMargin * 100)),
        numResults: source.numResults == null
            ? String(DEFAULT_CONSTRAINTS.numResults)
            : String(source.numResults),
        mustInclude: Array.isArray(source.mustInclude) ? source.mustInclude : [...DEFAULT_CONSTRAINTS.mustInclude],
        exclude: Array.isArray(source.exclude) ? source.exclude : [...DEFAULT_CONSTRAINTS.exclude]
    };
}

function parseNumberOrDefault(raw, fallback, { min, max, integer = false, label }) {
    const text = String(raw ?? '').trim();
    if (text === '') return { value: fallback };
    const parsed = Number(text.replace(',', '.'));
    if (!Number.isFinite(parsed)) {
        return { error: `Поле «${label}» должно содержать число.` };
    }
    const normalized = integer ? Math.round(parsed) : parsed;
    if (min != null && normalized < min) {
        return { error: `Поле «${label}» должно быть не меньше ${min}.` };
    }
    if (max != null && normalized > max) {
        return { error: `Поле «${label}» должно быть не больше ${max}.` };
    }
    return { value: normalized };
}

function resolveConstraintsPayload(inputs) {
    const sellingPriceText = String(inputs.sellingPrice ?? '').trim();
    let sellingPrice = '';
    if (sellingPriceText !== '') {
        const parsedPrice = Number(sellingPriceText.replace(',', '.'));
        if (!Number.isFinite(parsedPrice) || parsedPrice <= 0) {
            return { error: 'Цена для сравнения должна быть больше 0.' };
        }
        sellingPrice = parsedPrice;
    }

    const totalWeight = parseNumberOrDefault(inputs.totalWeightGrams, DEFAULT_CONSTRAINTS.totalWeightGrams, {
        min: 1,
        label: 'Общий вес сырья'
    });
    if (totalWeight.error) return totalWeight;

    const minIngredients = parseNumberOrDefault(inputs.minIngredients, DEFAULT_CONSTRAINTS.minIngredients, {
        min: 2,
        max: 10,
        integer: true,
        label: 'Минимум ингредиентов'
    });
    if (minIngredients.error) return minIngredients;

    const maxIngredients = parseNumberOrDefault(inputs.maxIngredients, DEFAULT_CONSTRAINTS.maxIngredients, {
        min: 3,
        max: 12,
        integer: true,
        label: 'Максимум ингредиентов'
    });
    if (maxIngredients.error) return maxIngredients;

    if (minIngredients.value > maxIngredients.value) {
        return { error: 'Минимум ингредиентов не может превышать максимум.' };
    }

    const maxCost = parseNumberOrDefault(inputs.maxCost, DEFAULT_CONSTRAINTS.maxCost, {
        min: 1,
        label: 'Себестоимость до'
    });
    if (maxCost.error) return maxCost;

    const minMarginPercent = parseNumberOrDefault(
        inputs.minProfitMarginPercent,
        Math.round(DEFAULT_CONSTRAINTS.minProfitMargin * 100),
        {
            min: 0,
            max: 100,
            label: 'Минимальная маржа, %'
        }
    );
    if (minMarginPercent.error) return minMarginPercent;

    const numResults = parseNumberOrDefault(inputs.numResults, DEFAULT_CONSTRAINTS.numResults, {
        min: 1,
        max: 10,
        integer: true,
        label: 'Количество вариантов'
    });
    if (numResults.error) return numResults;

    return {
        value: {
            minIngredients: minIngredients.value,
            maxIngredients: maxIngredients.value,
            maxCost: maxCost.value,
            sellingPrice,
            totalWeightGrams: totalWeight.value,
            mustInclude: inputs.mustInclude,
            exclude: inputs.exclude,
            minProfitMargin: minMarginPercent.value / 100,
            numResults: numResults.value
        }
    };
}

export default function OptimizationResults() {
    const [optimizationResults, setOptimizationResults] = useState(null);
    const [generatedAt, setGeneratedAt] = useState(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState(null);
    const [popularIngredients, setPopularIngredients] = useState([]);
    const [constraints, setConstraints] = useState(() => toConstraintInputs(DEFAULT_CONSTRAINTS));

    useEffect(() => {
        let active = true;
        const cached = readCachedOptimization();
        if (cached?.constraints) {
            setConstraints(toConstraintInputs({ ...DEFAULT_CONSTRAINTS, ...cached.constraints }));
        }

        const resultsPromise = cached
            ? Promise.resolve(cached.results)
            : ApiClient.optimizeRoll(DEFAULT_CONSTRAINTS);

        Promise.allSettled([
            ApiClient.getPopularIngredients(30),
            resultsPromise
        ]).then(([ingredientsResult, optimizationResult]) => {
            if (!active) return;

            if (ingredientsResult.status === 'fulfilled') {
                setPopularIngredients(ingredientsResult.value);
            }

            if (optimizationResult.status === 'fulfilled') {
                setOptimizationResults(optimizationResult.value);
                setGeneratedAt(cached?.savedAt || optimizationResult.value?.timestamp || new Date().toISOString());
            } else {
                setError('Не удалось подготовить стартовые варианты.');
            }
            setLoading(false);
        });

        return () => {
            active = false;
        };
    }, []);

    const rolls = useMemo(() => (
        optimizationResults?.optimizedRolls
        || optimizationResults?.results
        || []
    ), [optimizationResults]);

    const updateConstraint = (field, value) => {
        setConstraints((previous) => ({ ...previous, [field]: value }));
    };

    const addMustInclude = (ingredient) => {
        setConstraints((previous) => (
            previous.mustInclude.includes(ingredient)
                ? previous
                : { ...previous, mustInclude: [...previous.mustInclude, ingredient] }
        ));
    };

    const removeMustInclude = (ingredient) => {
        setConstraints((previous) => ({
            ...previous,
            mustInclude: previous.mustInclude.filter((item) => item !== ingredient)
        }));
    };

    const handleOptimize = async () => {
        const resolved = resolveConstraintsPayload(constraints);
        if (resolved.error) {
            setError(resolved.error);
            return;
        }
        const payload = resolved.value;
        setConstraints(toConstraintInputs(payload));
        setLoading(true);
        setError(null);
        try {
            const results = await ApiClient.optimizeRoll(payload);
            const timestamp = results?.timestamp || new Date().toISOString();
            setOptimizationResults(results);
            setGeneratedAt(timestamp);
            localStorage.setItem(OPT_CACHE_KEY, JSON.stringify({
                constraints: payload,
                results,
                savedAt: timestamp
            }));
        } catch (err) {
            setError(err.message || 'Не удалось выполнить оптимизацию.');
        } finally {
            setLoading(false);
        }
    };

    return (
        <section className={styles.optimizationContainer} aria-labelledby="optimization-heading">
            <div className={styles.sectionIntro}>
                <div>
                    <p className={styles.eyebrow}>Оптимизация меню</p>
                    <h2 id="optimization-heading">Найдите состав с лучшей экономикой</h2>
                    <p>Задайте ограничения. Себестоимость рассчитывается по основному складу; ограничения оценки указаны у каждого варианта.</p>
                </div>
                <span className={styles.stepBadge}><ExperimentOutlined /> Генетический алгоритм</span>
            </div>

            <div className={styles.optimizationContent}>
                <aside className={styles.constraintsPanel}>
                    <div className={styles.cardHeading}>
                        <span className={styles.cardIndex}>01</span>
                        <div>
                            <h3>Ограничения</h3>
                            <p>Условия для генерации вариантов.</p>
                        </div>
                    </div>

                    <div className={styles.constraintsGrid}>
                        <label className={styles.constraintItem} htmlFor="selling-price">
                            <span>Цена для сравнения, ₽</span>
                            <input id="selling-price" type="number" min="0.01" step="0.01"
                                placeholder="Медианная цена меню" value={constraints.sellingPrice}
                                onChange={(event) => updateConstraint('sellingPrice', event.target.value)} />
                        </label>
                        <label className={styles.constraintItem} htmlFor="raw-weight">
                            <span>Общий вес сырья, г</span>
                            <input id="raw-weight" type="number" min="1" step="0.1" value={constraints.totalWeightGrams}
                                onChange={(event) => updateConstraint('totalWeightGrams', event.target.value)} />
                        </label>
                        <label className={styles.constraintItem} htmlFor="min-ingredients">
                            <span>Минимум ингредиентов</span>
                            <input id="min-ingredients" name="minIngredients" type="number" min="2" max="10" autoComplete="off"
                                value={constraints.minIngredients}
                                onChange={(event) => updateConstraint('minIngredients', event.target.value)} />
                        </label>
                        <label className={styles.constraintItem} htmlFor="max-ingredients">
                            <span>Максимум ингредиентов</span>
                            <input id="max-ingredients" name="maxIngredients" type="number" min="3" max="12" autoComplete="off"
                                value={constraints.maxIngredients}
                                onChange={(event) => updateConstraint('maxIngredients', event.target.value)} />
                        </label>
                        <label className={styles.constraintItem} htmlFor="max-cost">
                            <span>Себестоимость до, ₽</span>
                            <input id="max-cost" name="maxCost" type="number" min="100" max="1000" step="50" autoComplete="off"
                                value={constraints.maxCost}
                                onChange={(event) => updateConstraint('maxCost', event.target.value)} />
                        </label>
                        <label className={styles.constraintItem} htmlFor="min-margin">
                            <span>Минимальная маржа, %</span>
                            <input id="min-margin" name="minProfitMargin" type="number" min="10" max="80" step="5" autoComplete="off"
                                value={constraints.minProfitMarginPercent}
                                onChange={(event) => updateConstraint('minProfitMarginPercent', event.target.value)} />
                        </label>
                        <label className={styles.constraintItem} htmlFor="result-count">
                            <span>Количество вариантов</span>
                            <input id="result-count" name="numResults" type="number" min="1" max="10" autoComplete="off"
                                value={constraints.numResults}
                                onChange={(event) => updateConstraint('numResults', event.target.value)} />
                        </label>
                    </div>

                    <div className={styles.mustIncludeSection}>
                        <div className={styles.labelRow}>
                            <h4>Обязательные ингредиенты</h4>
                            <span>{constraints.mustInclude.length}</span>
                        </div>
                        <div className={styles.ingredientsTags}>
                            {constraints.mustInclude.map((ingredient) => (
                                <span key={ingredient} className={styles.ingredientTag}>
                                    {ingredient}
                                    <button
                                        type="button"
                                        className={styles.removeTag}
                                        aria-label={`Убрать ${ingredient}`}
                                        onClick={() => removeMustInclude(ingredient)}
                                    >
                                        ×
                                    </button>
                                </span>
                            ))}
                        </div>

                        <h4 className={styles.subsectionTitle}>Добавить популярное</h4>
                        <div className={styles.popularIngredients}>
                            {popularIngredients.slice(0, 8).map((ingredient) => (
                                <button
                                    key={ingredient.name}
                                    type="button"
                                    className={`${styles.ingredientButton} ${
                                        constraints.mustInclude.includes(ingredient.name) ? styles.selected : ''
                                    }`}
                                    disabled={constraints.mustInclude.includes(ingredient.name)}
                                    onClick={() => addMustInclude(ingredient.name)}
                                >
                                    <PlusOutlined aria-hidden="true" />
                                    <span>{ingredient.name}</span>
                                </button>
                            ))}
                        </div>
                    </div>

                    <button
                        type="button"
                        className={`${styles.button} ${styles.buttonPrimary} ${styles.fullWidthButton}`}
                        onClick={handleOptimize}
                        disabled={loading}
                    >
                        <RocketOutlined aria-hidden="true" />
                        {loading ? 'Ищем варианты…' : 'Запустить оптимизацию'}
                    </button>
                </aside>

                <div className={styles.resultsPanel}>
                    <div className={styles.resultsHeader}>
                        <div>
                            <p className={styles.eyebrow}>Результат</p>
                            <h3>Рекомендованные рецепты</h3>
                        </div>
                        {generatedAt && <span>Обновлено в {formatTime(generatedAt)}</span>}
                    </div>

                    {error && <div className={styles.inlineError} role="alert">{error}</div>}
                    {loading && rolls.length === 0 && (
                        <div className={styles.centeredState} role="status">
                            <span className={styles.spinner} aria-hidden="true" />
                            <h3>Готовим стартовые варианты</h3>
                            <p>Это может занять несколько секунд.</p>
                        </div>
                    )}

                    {!loading && rolls.length === 0 && !error && (
                        <div className={styles.emptyResults}>
                            <ExperimentOutlined aria-hidden="true" />
                            <h3>Вариантов пока нет</h3>
                            <p>Измените ограничения и запустите оптимизацию.</p>
                        </div>
                    )}

                    <div className={styles.optimizationResults}>
                        {rolls.map((roll, index) => {
                            const score = getScore(roll);
                            const scoreClass = score >= 0.8
                                ? styles.scoreHigh
                                : score >= 0.6
                                    ? styles.scoreMedium
                                    : styles.scoreLow;
                            return (
                                <article key={`${roll.name || 'roll'}-${index}`} className={styles.optimizationCard}>
                                    <div className={styles.optimizationHeader}>
                                        <span className={styles.rankBadge}>0{index + 1}</span>
                                        <div>
                                            <h4>{roll.name || `Вариант ${index + 1}`}</h4>
                                            <span className={`${styles.scoreBadge} ${scoreClass}`}>
                                                <SafetyCertificateOutlined aria-hidden="true" />
                                                Относительный рейтинг {formatPercent(score, { fraction: true })}
                                            </span>
                                        </div>
                                    </div>

                                    <div className={styles.ingredientsTags}>
                                        {(roll.ingredients || []).map((ingredient) => (
                                            <span key={ingredient} className={styles.ingredientTag}>{ingredient}</span>
                                        ))}
                                    </div>

                                    <div className={styles.financialGrid}>
                                        <div>
                                            <span>Себестоимость</span>
                                            <strong>{formatCurrency(roll.estimatedCost ?? roll.cost)}</strong>
                                        </div>
                                        <div>
                                            <span>{roll.salesSource === 'ml' ? 'Порций в день с продажами' : 'Продажи не прогнозировались'}</span>
                                            <strong>{formatNumber(roll.predictedSales)}</strong>
                                        </div>
                                        <div>
                                            <span>Расчётная маржа в рублях</span>
                                            <strong>{formatCurrency(roll.estimatedProfit ?? roll.profit)}</strong>
                                        </div>
                                        <div>
                                            <span>Маржа</span>
                                            <strong>{formatPercent(roll.profitMargin, { fraction: true, digits: 1 })}</strong>
                                        </div>
                                    </div>

                                    <p>{roll.salesSource === 'ml' ? 'Оценка ML, не гарантия спроса' : 'Эвристический подбор, не прогноз продаж'}</p>
                                    <p>Цена для сравнения: {formatCurrency(roll.recommendedPrice)}</p>
                                    {(roll.warnings || []).map((warning) => <p key={warning}>{warning}</p>)}
                                    {(roll.explanation || roll.reasons) && (
                                        <div className={styles.reasons}>
                                            <strong>Почему этот вариант</strong>
                                            <p>{roll.explanation || roll.reasons}</p>
                                        </div>
                                    )}
                                </article>
                            );
                        })}
                    </div>
                </div>
            </div>
        </section>
    );
}
