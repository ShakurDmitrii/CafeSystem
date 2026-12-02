import { act, renderHook } from "@testing-library/react";
import { useState } from "react";
import { useVoiceOrder } from "./useVoiceOrder";
import { requestVoiceDraft } from "./voiceOrderApi";
import { MAX_RECORDING_MS } from "./voiceOrderSettings";

jest.mock("./voiceOrderApi");

class MockMediaRecorder {
    constructor(stream) {
        this.stream = stream;
        this.state = "inactive";
    }

    start() {
        this.state = "recording";
    }

    stop() {
        this.state = "inactive";
        window.setTimeout(() => {
            this.ondataavailable?.({ data: new Blob(["audio"]) });
            this.onstop?.();
        }, 1);
    }
}

const mediaDevices = Object.getOwnPropertyDescriptor(navigator, "mediaDevices");
const mediaRecorder = Object.getOwnPropertyDescriptor(window, "MediaRecorder");
const catalogByKey = new Map();
const stopTrack = jest.fn();

beforeEach(() => {
    jest.useFakeTimers();
    Object.defineProperty(navigator, "mediaDevices", {
        configurable: true,
        value: { getUserMedia: jest.fn().mockResolvedValue({ getTracks: () => [{ stop: stopTrack }] }) }
    });
    Object.defineProperty(window, "MediaRecorder", { configurable: true, value: MockMediaRecorder });
    requestVoiceDraft.mockResolvedValue({
        transcript: "два блюда на троих",
        personCount: 3,
        lines: [{ status: "MATCHED", qty: 2, candidates: [{ id: 1, name: "Суп" }] }]
    });
});

afterEach(() => {
    jest.useRealTimers();
    jest.clearAllMocks();
    if (mediaDevices) Object.defineProperty(navigator, "mediaDevices", mediaDevices);
    else delete navigator.mediaDevices;
    if (mediaRecorder) Object.defineProperty(window, "MediaRecorder", mediaRecorder);
    else delete window.MediaRecorder;
});

function useVoiceCart(active = true) {
    const [cart, setCartItems] = useState([{ entityKey: "dish-1", qty: 1 }]);
    return { cart, voice: useVoiceOrder({ active, catalogByKey, setCartItems }) };
}

test("timeout starts processing immediately and a manual stop cannot submit the same recording again", async () => {
    const { result } = renderHook(() => useVoiceCart());
    await act(() => result.current.voice.toggle());
    expect(result.current.voice.phase).toBe("recording");

    act(() => jest.advanceTimersByTime(MAX_RECORDING_MS));
    expect(result.current.voice.phase).toBe("processing");
    await act(() => result.current.voice.toggle());
    await act(async () => jest.advanceTimersByTime(1));

    expect(requestVoiceDraft).toHaveBeenCalledTimes(1);
    expect(stopTrack).toHaveBeenCalledTimes(1);
    expect(result.current.voice.phase).toBe("idle");
    expect(result.current.voice.personCount).toBe(3);
    expect(result.current.voice.result.added).toEqual([{ name: "Суп", qty: 2 }]);
    expect(result.current.cart).toEqual([{ entityKey: "dish-1", qty: 3 }]);
});

test("closing the modal during auto-stop discards the recording", async () => {
    const { result, rerender } = renderHook(({ active }) => useVoiceCart(active), {
        initialProps: { active: true }
    });
    await act(() => result.current.voice.toggle());
    act(() => jest.advanceTimersByTime(MAX_RECORDING_MS));
    rerender({ active: false });
    await act(async () => jest.advanceTimersByTime(1));

    expect(requestVoiceDraft).not.toHaveBeenCalled();
    expect(stopTrack).toHaveBeenCalledTimes(1);
    expect(result.current.voice.phase).toBe("idle");
    expect(result.current.voice.error).toBeNull();
});
