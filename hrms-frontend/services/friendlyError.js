// When a screen needs an API that the running backend does not have yet, the backend answers
// "The requested resource was not found" (404). That message does not tell the user what to do,
// so we explain it.
export const friendlyError = (e, what = "This feature") => {
  const m = (e && e.message) || String(e || "");
  if (/not found|404|no static resource|method not allowed|405/i.test(m)) {
    return `${what} is not available on the backend that is running. Start the backend from the branch that has it (ask Naresh which one), then reload this page.`;
  }
  return m;
};
