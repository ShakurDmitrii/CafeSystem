import { renderHook, waitFor } from "@testing-library/react";
import useHomeDashboard from "./useHomeDashboard";

const originalFetch = global.fetch;

afterEach(() => {
    global.fetch = originalFetch;
});

test("skips shifts without an employee code and preserves known and unknown employees", async () => {
    const data = "2024-01-15";
    const responses = {
        "/api/shifts": [
            { data },
            { data, personCode: null },
            { data, personCode: "" },
            { data, personCode: 1 },
            { data, personCode: 2 },
            { data, personIds: [3] },
            { data, personNames: ["Ольга"] }
        ],
        "/api/persons": [
            { personID: 1, name: "Мария" },
            { personID: 3, name: "Анна" }
        ]
    };
    global.fetch = jest.fn(async (url) => ({
        ok: true,
        json: async () => Object.entries(responses).find(([path]) => url.endsWith(path))?.[1] ?? []
    }));

    const { result } = renderHook(() => useHomeDashboard(null));

    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.data.workers).toEqual(["Мария", "Сотрудник #2", "Анна", "Ольга"]);
});
