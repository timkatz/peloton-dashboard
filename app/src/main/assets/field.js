// Installed in a single top-level provider document after a local button tap.
// The transferred port belongs only to the original field and is never reused.
(function (nonce, origin) {
  const field = document.activeElement;
  function kind() {
    if (location.origin !== origin || window !== top || !document.hasFocus() ||
        field !== document.activeElement || !(field instanceof HTMLInputElement) ||
        field.disabled || field.readOnly || !field.getClientRects().length ||
        /new-password|one-time-code|cc-/i.test(field.autocomplete)) return "";
    if (field.type === "password") return "password";
    if (field.type === "email" || (field.type === "text" &&
        /e-?mail|user.?name|login|identifier/i.test([field.name, field.id, field.autocomplete, field.placeholder, field.getAttribute("aria-label")].join(" ")))) return "account";
    return "";
  }
  const initial = kind();
  if (!initial) return false;
  let port;
  const expiry = setTimeout(cancel, 90000);
  function cancel() {
    clearTimeout(expiry);
    window.removeEventListener("message", connect);
    window.removeEventListener("pagehide", cancel);
    field.removeEventListener("blur", cancel);
    if (port) {
      port.postMessage("closed");
      port.close();
    }
  }
  function connect(e) {
    if (e.data !== nonce || e.ports.length !== 1) return;
    window.removeEventListener("message", connect);
    port = e.ports[0];
    if (kind() !== initial) return cancel();
    port.onmessage = event => {
      const value = event.data;
      if (kind() === initial && typeof value === "string" && value.length && value.length <= 256 &&
          !/[\x00-\x1f\x7f]/.test(value) && (field.maxLength < 0 || value.length <= field.maxLength)) {
        Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set.call(field, value);
        field.dispatchEvent(new Event("input", { bubbles: true }));
        field.dispatchEvent(new Event("change", { bubbles: true }));
      }
      cancel();
    };
    port.postMessage(initial);
  }
  field.addEventListener("blur", cancel, { once: true });
  window.addEventListener("pagehide", cancel, { once: true });
  window.addEventListener("message", connect);
  return true;
})
