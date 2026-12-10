import api from "./api";

export const signup = (data) => api.post("/auth/signup", data);

export const login = async (data) => {
  const res = await api.post("/auth/login", data);
  const d = res.data || {};
  if (d.token) localStorage.setItem("token", d.token);

  const name = d.fullName || d.user?.fullName;
  if (name) localStorage.setItem("fullName", name);

  const role = d.role || d.user?.role;
  if (role) localStorage.setItem("role", role);

  const employeeId = d.employeeId || d.user?.employeeId;
  if (employeeId) localStorage.setItem("employeeId", String(employeeId));

  return res;
};

// POST /api/v1/auth/forgot-password   { email }
// The backend replies 404 if the email is not a registered user. In local mode it
// prints "RESET LINK" and "TOKEN" in the backend console instead of sending mail.
export const forgotPassword = (data) => api.post("/auth/forgot-password", data);

// POST /api/v1/auth/reset-password   { token, newPassword }
// 200 { message } on success, 400 if the token is invalid or expired (15 minutes, one use)
export const resetPassword = (data) => api.post("/auth/reset-password", data);

// ---- OTP forgot-password (Naresh's ForgotPasswordOtpController) -------------------------
// All three are public: no token needed.
// POST /api/v1/auth/forgot-password/send-otp    { email, preferredEmail? }
//   200 { message, sentTo, expiresInMinutes, deliveryMode, devOtp? }   404 unknown e-mail, 429 wait 30 s
export const sendResetOtp = (data) => api.post("/auth/forgot-password/send-otp", data);

// POST /api/v1/auth/forgot-password/verify-otp  { email, otp }
//   200 { valid: true, message }                400 wrong / expired OTP
export const verifyResetOtp = (data) => api.post("/auth/forgot-password/verify-otp", data);

// POST /api/v1/auth/forgot-password/reset-password  { email, otp, newPassword, confirmPassword }
//   200 { message }                             400 wrong OTP / passwords differ
export const resetPasswordWithOtp = (data) => api.post("/auth/forgot-password/reset-password", data);
