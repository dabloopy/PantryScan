
/**
 * The main entry point for static pages to call the backend API.
 *  (Revealed as window.api for static pages to use.)
 * Wraps fetch() to send/receive JSON and throw an Error on non-2xx responses.
 *    - non-2xx responses are expected to be JSON bodies of the form {status, message}.
 *     - try { items = await api(`/api/profiles/${id}/pantry`); }
        catch (e) { showError(e.message); }
 * 
 * @param {*} path 
 * @param {*} options 
 * @returns 
 */
async function api(path, options = {}) {
  const init = { method: options.method || "GET", headers: {} };
  if (options.body !== undefined) {
    init.headers["Content-Type"] = "application/json";
    init.body = JSON.stringify(options.body);
  }

  const response = await fetch(path, init);

  if (!response.ok) {
    let message = response.statusText;
    try {
      const error = await response.json();   // ApiError from ApiExceptionHandler
      if (error.message) message = error.message;
    } catch (_) {
      // body wasn't JSON (proxy error, etc.) -- keep statusText
    }
    const err = new Error(message);
    err.status = response.status;
    throw err;
  }

  if (response.status === 204) return null;   // no content
  return response.json();
}

// Read ?profile=N from the page URL; every static page is scoped to one profile.
function profileIdFromUrl() {
  const id = new URLSearchParams(window.location.search).get("profile");
  if (!id) throw new Error("missing ?profile=<id> in the URL");
  return id;
}