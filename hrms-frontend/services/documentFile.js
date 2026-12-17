// Open / preview / save a stored document SAFELY.
// The raw file address (http://localhost:8080/uploads/...) needs the login token, and a normal link or
// iframe cannot send it -> "403 Whitelabel Error Page". So the file is fetched with the token (Bearer),
// turned into a temporary blob: address, and shown from that. The real file path is never exposed.
import { API_URL, request } from "./api";

const getToken = () => {
  try {
    return localStorage.getItem("token") || "";
  } catch {
    return "";
  }
};

const isApiUrl = (url) => {
  try {
    return new URL(url, API_URL).origin === new URL(API_URL).origin;
  } catch {
    return false;
  }
};

// ask the backend for the file address (GET /documents/{id}/file); fall back to the stored one
async function resolveUrl(doc) {
  if (doc.id) {
    try {
      const data = await request(`/api/v1/documents/${doc.id}/file`);
      if (data?.url) return data.url;
    } catch (e) {
      // only a "not found" may fall back to the stored link; 423 quarantined / 403 etc. must stop here
      if (!/not found|404/i.test(e.message || "")) throw e;
    }
  }
  return doc.fileUrl || "";
}

// returns { url, direct } - direct = already a signed link (e.g. S3) that opens without the token
export async function loadDocumentBlob(doc) {
  const url = await resolveUrl(doc);
  if (!url) throw new Error("No file is attached to this document.");
  if (!isApiUrl(url)) return { url, direct: true };
  const res = await fetch(url, { headers: { Authorization: `Bearer ${getToken()}` } });
  if (res.status === 401 || res.status === 403) {
    throw new Error("You are not allowed to open this file. Log in again, or ask HR.");
  }
  if (res.status === 404) throw new Error("The file was not found on the server.");
  if (!res.ok) throw new Error("Could not load the file.");
  return { url: URL.createObjectURL(await res.blob()), direct: false };
}

// open in a new tab (the blank tab is opened first so the browser does not block the popup)
export async function openDocument(doc) {
  const tab = window.open("", "_blank");
  try {
    const file = await loadDocumentBlob(doc);
    if (tab) tab.location.href = file.url;
    else window.location.href = file.url;
  } catch (e) {
    if (tab) tab.close();
    throw e;
  }
}

export async function saveDocument(doc) {
  const file = await loadDocumentBlob(doc);
  const link = document.createElement("a");
  link.href = file.url;
  link.download = doc.fileName || "document";
  document.body.appendChild(link);
  link.click();
  link.remove();
  if (!file.direct) setTimeout(() => URL.revokeObjectURL(file.url), 10000);
}
