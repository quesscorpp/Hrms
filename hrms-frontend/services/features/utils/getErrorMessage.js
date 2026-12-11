// T-FE1 (Tintu): reads the standard backend error body
//   { success:false, message, errorCode, details:{field:[..]}, timestamp }
// and still understands the old bodies { message, errors } and plain text.
function fieldMessages(d) {
  const f = d?.details && Object.keys(d.details).length ? d.details : d?.errors;
  if (!f || typeof f !== "object") return "";
  return Object.values(f).flat().join(", ");
}

export function getErrorMessage(result) {
  const d = result?.data;
  if (!result?.status) {
    if (typeof d === "string" && d) return d;
    if (d?.message || d?.error) return d.message || d.error;
    return "Cannot connect to the server. Please check that the backend is running.";
  }
  if (typeof d === "string" && d) return d;
  return d?.message || fieldMessages(d) || d?.error || `Something went wrong (status ${result.status}).`;
}
