// S-FE1 (Srilekha): one shared base URL (default http://localhost:8080) and the envelope helper
import { API_URL, unwrapEnvelope } from "./api";

export const loginUser = async (loginData) => {
  const response = await fetch(
    `${API_URL}/api/v1/auth/login`,
    {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
      },
      body: JSON.stringify(loginData),
    }
  );

  const body = await response.json();
  const data = unwrapEnvelope(body); // T-FE2: accepts { success, data } as well as the plain body

  if (!response.ok) {
    throw new Error(
      body.message || data.message || "Invalid email or password"
    );
  }

  return data;
};

export const logoutUser = async () => {
  const token = localStorage.getItem("token");

  try {
    const response = await fetch(
      `${API_URL}/api/v1/auth/logout`,
      {
        method: "POST",
        headers: {
          Authorization: `Bearer ${token}`,
          "Content-Type": "application/json",
        },
      }
    );

    return response;
  } catch (error) {
    console.error("Logout API error:", error);
    throw error;
  }
};