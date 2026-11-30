importScripts("bergamot-translator.js", "firefox-bergamot-utils.js");

async function readBytes(path) {
  const response = await fetch(path);
  if (!response.ok) throw new Error(path + " HTTP " + response.status);
  return response.arrayBuffer();
}

async function startBergamot() {
  const [wasm, weights, vocab] = await Promise.all([
    readBytes("bergamot-translator.wasm"),
    readBytes("model.enru.intgemm.alphas.bin"),
    readBytes("vocab.enru.spm"),
  ]);
  const bergamot = await BergamotUtils.initializeWasm(wasm);
  const model = BergamotUtils.constructSingleTranslationModel(bergamot, {
    sourceLanguage: "en",
    targetLanguage: "ru",
    languageModelFiles: {
      model: {record: {name: "model.enru.intgemm.alphas.bin"}, buffer: weights},
      vocab: {buffer: vocab},
    },
  });
  return {bergamot, model, service: new bergamot.BlockingService({cacheSize: 0})};
}

self.onmessage = async ({data: segments}) => {
  let service;
  let model;
  let bergamot;
  try {
    const start = performance.now();
    ({bergamot, model, service} = await startBergamot());
    const ready = performance.now();
    const output = segments.map(({text, html}) => {
      const {messages, options} = BergamotUtils.getTranslationArgs(bergamot, text, html);
      let vector;
      let response;
      try {
        vector = service.translate(model, messages, options);
        if (vector.size() !== 1) throw new Error("Unexpected translation response count");
        response = vector.get(0);
        return response.getTranslatedText();
      } finally {
        response?.delete();
        vector?.delete();
        messages.delete();
        options.delete();
      }
    });
    self.postMessage({segments: output, loadMs: ready - start, inferenceMs: performance.now() - ready});
  } catch (error) {
    self.postMessage({error: String(error), stack: error?.stack});
  } finally {
    service?.delete();
    model?.delete();
  }
};
