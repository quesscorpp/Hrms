// T-FE2 (frontend side): understands the backend ApiResponse envelope
//   success: { success: true,  data: ..., timestamp: "..." }
//   error:   { success: false, message, errorCode, details: { field: [..] }, errors, timestamp }
// Old plain responses pass through unchanged, so nothing breaks whether the backend
// switch  hrms.api.wrap-success  is off or on.

export const isEnvelope = (body) =>
  body !== null &&
  typeof body === "object" &&
  !Array.isArray(body) &&
  typeof body.success === "boolean" &&
  "timestamp" in body &&
  ("data" in body || "message" in body);

// Success: returns body.data (what the screens received before the envelope existed).
// success=false inside a 200 answer (should not happen): throws the backend message.
export const unwrapEnvelope = (body) => {
  if (!isEnvelope(body)) return body;
  if (!body.success) throw new Error(body.message || "Request failed");
  return body.data ?? {};
};
