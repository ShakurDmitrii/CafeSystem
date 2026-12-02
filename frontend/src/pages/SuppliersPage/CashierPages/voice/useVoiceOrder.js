import { useCallback, useEffect, useRef, useState } from "react";
import { applyVoiceDraft, candidateToCartItem, mergeIntoCart } from "./voiceDraft";
import { requestVoiceDraft } from "./voiceOrderApi";
import { getVoiceHotkey, setVoiceHotkey } from "./voiceOrderSettings";
import { useVoiceHotkey } from "./useVoiceHotkey";
import { isVoiceRecordingSupported, useVoiceRecorder } from "./useVoiceRecorder";

/**
 * Связывает запись, горячую клавишу, запрос к серверу и корзину окна выбора блюд.
 * Фазы: idle → recording → processing → idle. Результат последнего распознавания
 * хранится до нового запроса или до закрытия окна.
 */
export function useVoiceOrder({ active, disabled, catalogByKey, setCartItems }) {
    const supported = isVoiceRecordingSupported();
    const [hotkey, setHotkeyState] = useState(getVoiceHotkey);
    const [phase, setPhase] = useState("idle");
    const [error, setError] = useState(null);
    const [result, setResult] = useState(null);
    const [personCount, setPersonCount] = useState(null);
    const abortRef = useRef(null);
    const finishingRef = useRef(null);

    const processBlob = useCallback(async (blob) => {
        if (!blob) {
            setPhase("idle");
            setError("Запись оказалась пустой. Попробуйте ещё раз.");
            return;
        }
        const controller = new AbortController();
        abortRef.current = controller;
        try {
            const draft = await requestVoiceDraft(blob, { signal: controller.signal });
            if (controller.signal.aborted) return;
            const summary = applyVoiceDraft([], draft, catalogByKey);
            setCartItems((current) => applyVoiceDraft(current, draft, catalogByKey).cartItems);
            setResult({
                transcript: summary.transcript,
                added: summary.added,
                ambiguous: summary.ambiguous,
                unrecognized: summary.unrecognized,
                personCount: summary.personCount
            });
            if (summary.personCount) setPersonCount(summary.personCount);
            setError(null);
        } catch (requestError) {
            if (controller.signal.aborted || requestError?.name === "AbortError") return;
            setError(requestError?.message || "Не удалось распознать запись.");
        } finally {
            if (abortRef.current === controller) {
                abortRef.current = null;
                setPhase("idle");
            }
        }
    }, [catalogByKey, setCartItems]);

    const finishRecording = useCallback(async (stopRecording) => {
        if (finishingRef.current) return;
        const recording = stopRecording();
        finishingRef.current = recording;
        setPhase("processing");
        const blob = await recording;
        if (finishingRef.current !== recording) return;
        try {
            await processBlob(blob);
        } finally {
            if (finishingRef.current === recording) finishingRef.current = null;
        }
    }, [processBlob]);

    const { start, stop, cancel: cancelRecording } = useVoiceRecorder({ onAutoStop: finishRecording });

    const cancel = useCallback(() => {
        finishingRef.current = null;
        abortRef.current?.abort();
        abortRef.current = null;
        cancelRecording();
        setPhase("idle");
    }, [cancelRecording]);

    const reset = useCallback(() => {
        cancel();
        setError(null);
        setResult(null);
        setPersonCount(null);
    }, [cancel]);

    useEffect(() => {
        if (!active) reset();
    }, [active, reset]);

    useEffect(() => () => {
        finishingRef.current = null;
        abortRef.current?.abort();
    }, []);

    const toggle = useCallback(async () => {
        if (disabled || !supported) return;
        if (phase === "processing") return;
        if (phase === "recording") {
            await finishRecording(stop);
            return;
        }
        setError(null);
        setResult(null);
        try {
            await start();
            setPhase("recording");
        } catch (startError) {
            setError(startError?.message || "Не удалось включить микрофон.");
            setPhase("idle");
        }
    }, [disabled, supported, phase, finishRecording, start, stop]);

    useVoiceHotkey({
        enabled: active && supported,
        hotkey,
        isRecording: phase === "recording",
        onToggle: toggle,
        onCancel: cancel
    });

    const pickCandidate = useCallback((entry, candidate) => {
        setCartItems((current) => mergeIntoCart(current, candidateToCartItem(candidate, entry.qty, catalogByKey)));
        setResult((current) => {
            if (!current) return current;
            return {
                ...current,
                added: [...current.added, { name: candidate.name, qty: entry.qty }],
                ambiguous: current.ambiguous.filter((item) => item !== entry)
            };
        });
    }, [catalogByKey, setCartItems]);

    const changeHotkey = useCallback((key) => {
        setVoiceHotkey(key);
        setHotkeyState(key);
    }, []);

    return {
        supported,
        phase,
        hotkey,
        error,
        result,
        personCount,
        toggle,
        cancel,
        pickCandidate,
        dismiss: () => setResult(null),
        changeHotkey
    };
}
