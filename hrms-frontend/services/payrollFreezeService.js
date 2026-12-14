// S-4.1  Payroll Freeze flag (Naresh N-4.1)
//   GET /api/v1/payroll/freeze  -> { flagKey, enabled, reason, updatedBy, updatedAt }   (any logged-in user)
//   PUT /api/v1/payroll/freeze  { enabled, reason }                                      (HR Admin / Finance Admin / Super Admin)
// While the flag is ON the backend answers 403 to attendance and salary-structure edits.
import { request } from "./api";
import { ENDPOINTS } from "./endpoints";

const normalize = (d) => ({
  enabled: Boolean(d?.enabled),
  reason: d?.reason || "",
  updatedBy: d?.updatedBy || "",
  updatedAt: d?.updatedAt || "",
});

export const getFreeze = async () => normalize(await request(ENDPOINTS.payrollFreeze));

export const setFreeze = async (enabled, reason) =>
  normalize(
    await request(ENDPOINTS.payrollFreeze, {
      method: "PUT",
      body: JSON.stringify({ enabled, reason: reason || null }),
    })
  );
