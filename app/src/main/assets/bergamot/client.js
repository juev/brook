(() => {
  const bridge = window.BergamotBridge;
  const worker = new Worker("worker.js");
  let finished = false;

  const fail = error => {
    if (finished) return;
    finished = true;
    worker.terminate();
    bridge.error(String(error?.message || error));
  };

  worker.onmessage = ({data}) => {
    if (finished) return;
    finished = true;
    worker.terminate();
    bridge.result(JSON.stringify(data));
  };
  worker.onerror = event => fail(event.message || "Bergamot worker failed");
  worker.onmessageerror = () => fail("Bergamot worker returned an unreadable response");

  window.Brook = {
    translate(segments, language) {
      if (typeof language !== "string" || !/^[a-z]{2}$/.test(language) ||
          !Array.isArray(segments) || segments.some(segment =>
        !segment || typeof segment.text !== "string" || typeof segment.html !== "boolean")) {
        fail("Invalid translation input");
        return;
      }
      worker.postMessage({segments, language});
    },
  };

  bridge.ready();
})();
