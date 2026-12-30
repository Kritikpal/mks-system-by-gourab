import { API_URL } from "@/config/env";
import { tokenStorage } from "@/lib/auth/token-storage";

export class ApiError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.name = "ApiError";
    this.status = status;
  }
}

const FALLBACK_MESSAGES: Record<number, string> = {
  400: "Please check the details and try again.",
  401: "Your session has expired. Please sign in again.",
  403: "You do not have access to this.",
  404: "Not found.",
  409: "This conflicts with existing data.",
};

let unauthorizedHandler: (() => void) | null = null;

/** Called when the server rejects a request that carried a token (expired or revoked). */
export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

async function toError(response: Response): Promise<ApiError> {
  let message = FALLBACK_MESSAGES[response.status] ?? "Something went wrong. Please try again.";
  try {
    const body: unknown = await response.json();
    if (body && typeof body === "object" && "message" in body && typeof body.message === "string" && body.message) {
      message = body.message;
    }
  } catch {
    // The body was not JSON; keep the fallback message.
  }
  return new ApiError(response.status, message);
}

async function send(path: string, init: RequestInit): Promise<Response> {
  const token = tokenStorage.get();
  const headers = new Headers(init.headers);
  if (token) {
    headers.set("Authorization", `Bearer ${token}`);
  }
  let response: Response;
  try {
    response = await fetch(`${API_URL}${path}`, { ...init, headers });
  } catch {
    throw new ApiError(0, "Cannot reach the server. Check your connection.");
  }
  if (!response.ok) {
    if (response.status === 401 && token) {
      tokenStorage.clear();
      unauthorizedHandler?.();
    }
    throw await toError(response);
  }
  return response;
}

export async function apiGet<T>(path: string): Promise<T> {
  return (await send(path, {})).json() as Promise<T>;
}

export async function apiSend<T>(method: "POST" | "PUT" | "DELETE", path: string, body?: unknown): Promise<T> {
  const init: RequestInit = { method };
  if (body !== undefined) {
    init.headers = { "Content-Type": "application/json" };
    init.body = JSON.stringify(body);
  }
  const response = await send(path, init);
  return (response.status === 204 ? undefined : await response.json()) as T;
}

/**
 * POSTs JSON and reads the answer as server-sent events, calling onEvent for each until the stream ends.
 * Every event's data is JSON. Aborting the signal stops the request.
 */
export async function apiEvents(
  path: string,
  body: unknown,
  onEvent: (event: string, data: unknown) => void,
  signal: AbortSignal,
): Promise<void> {
  const response = await send(path, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
    signal,
  });
  if (!response.body) {
    throw new ApiError(0, "The server sent no answer.");
  }
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = "";
  for (;;) {
    const { value, done } = await reader.read();
    if (done) {
      return;
    }
    const frames = (buffer + value).split("\n\n");
    buffer = frames.pop() ?? "";
    for (const frame of frames) {
      const lines = frame.split("\n");
      const event = lines.find((line) => line.startsWith("event:"))?.slice(6).trim() ?? "message";
      const data = lines.filter((line) => line.startsWith("data:")).map((line) => line.slice(5)).join("\n");
      if (data) {
        onEvent(event, JSON.parse(data));
      }
    }
  }
}

export async function apiUpload<T>(path: string, form: FormData): Promise<T> {
  return (await send(path, { method: "POST", body: form })).json() as Promise<T>;
}

function fileNameFrom(header: string | null, fallback: string): string {
  const encoded = header?.match(/filename\*=UTF-8''([^;]+)/i)?.[1];
  if (encoded) {
    return decodeURIComponent(encoded);
  }
  return header?.match(/filename="?([^";]+)"?/i)?.[1] ?? fallback;
}

/** Fetches a protected binary resource (e.g. image preview) as a Blob. */
export async function apiBlob(path: string): Promise<Blob> {
  const response = await send(path, {});
  return response.blob();
}

/** Downloads a protected file by sending the token, then saving the result in the browser. */
export async function apiDownload(path: string, fallbackName: string): Promise<void> {
  const response = await send(path, {});
  const blob = await response.blob();
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = fileNameFrom(response.headers.get("Content-Disposition"), fallbackName);
  link.click();
  URL.revokeObjectURL(url);
}
