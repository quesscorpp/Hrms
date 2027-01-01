import { request } from "../api";

// Backend contract (Naresh, branch feat/notifications-api):
//   GET   /api/v1/notifications?page=0&size=20  ->  { unreadCount, items: [{ id, title, message, type, referenceId, read, createdAt }] }
//   PATCH /api/v1/notifications/{id}/read       ->  marks one as read
//   PATCH /api/v1/notifications/read-all        ->  marks all as read
export const NOTIFICATIONS_PATH = "/api/v1/notifications";

// Never throws: if the API fails, the bell still shows and the panel says "No notifications yet".
export async function getNotifications() {
  try {
    const d = await request(`${NOTIFICATIONS_PATH}?page=0&size=20`);
    const list = Array.isArray(d) ? d : d?.items ?? d?.content ?? [];
    const items = Array.isArray(list) ? list : [];
    const unreadCount = Number.isFinite(Number(d?.unreadCount)) ? Number(d.unreadCount) : items.filter((n) => !n.read).length;
    return { items, unreadCount };
  } catch {
    return { items: [], unreadCount: 0 };
  }
}

export const markNotificationRead = (id) => request(`${NOTIFICATIONS_PATH}/${id}/read`, { method: "PATCH" });
export const markAllNotificationsRead = () => request(`${NOTIFICATIONS_PATH}/read-all`, { method: "PATCH" });
