"use client";

import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import AuthLayout from "../layouts/AuthLayout.jsx";
import InputField from "../InputField.jsx";
import Alert from "../Alert.jsx";
import {
  sendResetOtp,
  verifyResetOtp,
  resetPasswordWithOtp,
} from "../../../../services/features/authService.js";
import { callApi } from "../../../../services/features/utils/callApi.js";
import { getErrorMessage } from "../../../../services/features/utils/getErrorMessage.js";

// Forgot password with a 6-digit OTP, 3 steps on one page:
//   1. e-mail  -> POST /auth/forgot-password/send-otp
//   2. OTP     -> POST /auth/forgot-password/verify-otp
//   3. new password -> POST /auth/forgot-password/reset-password
// In local mode (no Brevo key) the backend returns the OTP in `devOtp`; it is shown in a
// yellow box so you can test without an inbox. It is never shown when the backend sends none.
const RESEND_SECONDS = 30; // same as backend app.otp.resend-cooldown-seconds

export default function ForgotPasswordPage() {
  const router = useRouter();
  const [step, setStep] = useState(1);
  const [email, setEmail] = useState("");
  const [otp, setOtp] = useState("");
  const [form, setForm] = useState({ newPassword: "", confirmPassword: "" });
  const [errors, setErrors] = useState({});
  const [loading, setLoading] = useState(false);
  const [alert, setAlert] = useState({ type: "", message: "" });
  const [sentInfo, setSentInfo] = useState(null);
  const [cooldown, setCooldown] = useState(0);
    const sending = useRef(false);

  useEffect(() => {
    if (cooldown <= 0) return undefined;
    const t = setTimeout(() => setCooldown((c) => c - 1), 1000);
    return () => clearTimeout(t);
  }, [cooldown]);

  const clearMessages = () => setAlert({ type: "", message: "" });

  const sendOtp = async () => {
    clearMessages();
    if (!/^\S+@\S+\.\S+$/.test(email.trim())) {
      setErrors({ email: "Enter a valid email address" });
      return;
    }
        if (sending.current) return; // ignore a second click while the first OTP request is running
    setErrors({});
    sending.current = true;
    setLoading(true);
    const result = await callApi(() => sendResetOtp({ email: email.trim() }));
    setLoading(false);
    sending.current = false;

    if (result.ok) {
      setSentInfo(result.data || {});
      setStep(2);
      setOtp("");
      setCooldown(RESEND_SECONDS);
      setAlert({
        type: "success",
        message: result.data?.message || "We sent a 6-digit OTP to your email.",
      });
    } else {
      setAlert({ type: "error", message: getErrorMessage(result) });
    }
  };

  const verifyOtp = async () => {
    clearMessages();
    if (!/^\d{6}$/.test(otp)) {
      setErrors({ otp: "Enter the 6-digit OTP" });
      return;
    }
    setErrors({});
    setLoading(true);
    const result = await callApi(() => verifyResetOtp({ email: email.trim(), otp }));
    setLoading(false);

    if (result.ok && result.data?.valid !== false) {
      setStep(3);
      setAlert({ type: "success", message: "OTP verified. Choose a new password." });
    } else {
      setAlert({ type: "error", message: getErrorMessage(result) || "Invalid or expired OTP" });
    }
  };

  const resetPassword = async () => {
    clearMessages();
    const e = {};
    if (form.newPassword.length < 8) e.newPassword = "Password must be at least 8 characters";
    if (!form.confirmPassword) e.confirmPassword = "Please confirm your password";
    else if (form.newPassword !== form.confirmPassword) e.confirmPassword = "Passwords do not match";
    setErrors(e);
    if (Object.keys(e).length) return;

    setLoading(true);
    const result = await callApi(() =>
      resetPasswordWithOtp({
        email: email.trim(),
        otp,
        newPassword: form.newPassword,
        confirmPassword: form.confirmPassword,
      })
    );
    setLoading(false);

    if (result.ok) {
      setStep(4);
      setAlert({
        type: "success",
        message: result.data?.message || "Password has been reset successfully. Redirecting to login...",
      });
      setTimeout(() => router.push("/login"), 2500);
    } else {
      setAlert({ type: "error", message: getErrorMessage(result) });
    }
  };

  const onSubmit = (ev) => {
    ev.preventDefault();
    if (step === 1) sendOtp();
    else if (step === 2) verifyOtp();
    else if (step === 3) resetPassword();
  };

  const subtitles = {
    1: "Enter your account email and we'll send you a 6-digit OTP",
    2: "Enter the OTP we sent to your email",
    3: "Choose a new password for your account",
    4: "All done",
  };

  const buttonLabel = {
    1: loading ? "Sending..." : "Send OTP",
    2: loading ? "Verifying..." : "Verify OTP",
    3: loading ? "Saving..." : "Reset Password",
  }[step];

  return (
    <AuthLayout title="Forgot password?" subtitle={subtitles[step]}>
      <Alert type={alert.type} message={alert.message} />

      {/* local mode only: backend sends the OTP back because no e-mail service is configured */}
      {step === 2 && sentInfo?.devOtp && (
        <div className="mb-4 rounded-xl border border-amber-400/40 bg-amber-400/10 p-3 text-sm text-amber-200">
          Local test mode (no email sent). Your OTP is <b className="tracking-widest">{sentInfo.devOtp}</b>
        </div>
      )}

      {step !== 4 && (
        <form onSubmit={onSubmit} noValidate className="space-y-4">
          {step === 1 && (
            <InputField label="Email" name="email" type="email" placeholder="you@company.com"
              value={email} onChange={(e) => setEmail(e.target.value)} error={errors.email} />
          )}

          {step === 2 && (
            <>
              <p className="text-sm text-slate-300">
                OTP sent to <b>{sentInfo?.sentTo || email}</b>
                {sentInfo?.expiresInMinutes ? ` (valid for ${sentInfo.expiresInMinutes} minutes)` : ""}.
              </p>
              <InputField label="OTP" name="otp" type="text" placeholder="6-digit OTP"
                value={otp} onChange={(e) => setOtp(e.target.value.replace(/\D/g, "").slice(0, 6))}
                error={errors.otp} />
            </>
          )}

          {step === 3 && (
            <>
              <InputField label="New Password" name="newPassword" type="password" placeholder="Min 8 characters"
                value={form.newPassword} onChange={(e) => setForm({ ...form, newPassword: e.target.value })}
                error={errors.newPassword} />
              <InputField label="Confirm Password" name="confirmPassword" type="password" placeholder="Re-enter password"
                value={form.confirmPassword} onChange={(e) => setForm({ ...form, confirmPassword: e.target.value })}
                error={errors.confirmPassword} />
            </>
          )}

          <button disabled={loading}
            className="flex w-full items-center justify-center gap-2 rounded-full bg-sky-500 py-3 text-sm font-semibold text-white transition hover:bg-sky-400 active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-70">
            {buttonLabel}
          </button>

          {step === 2 && (
            <div className="flex items-center justify-between text-sm">
              <button type="button" disabled={loading || cooldown > 0} onClick={sendOtp}
                className="font-medium text-sky-400 hover:underline disabled:cursor-not-allowed disabled:text-slate-500 disabled:no-underline">
                {cooldown > 0 ? `Resend OTP in ${cooldown}s` : "Resend OTP"}
              </button>
              <button type="button" onClick={() => { setStep(1); clearMessages(); setErrors({}); }}
                className="text-slate-300 hover:underline">
                Change email
              </button>
            </div>
          )}
        </form>
      )}

      <p className="mt-5 text-center text-sm text-slate-300">
        <Link href="/login" className="font-medium text-sky-400 hover:underline">
          ← Back to Login
        </Link>
      </p>
    </AuthLayout>
  );
}
