(function (root, factory) {
    const api = factory();
    if (typeof module === "object" && module.exports) module.exports = api;
    else root.BrowserAudio = api;
})(typeof globalThis === "undefined" ? this : globalThis, function () {
    "use strict";

    const FREQUENCIES = [60, 250, 1000, 4000, 16000];
    const PRESETS = Object.freeze({
        Flat: [0, 0, 0, 0, 0],
        Bass: [5, 3, 0, -1, -1],
        Vocal: [-2, -1, 3, 2, -1],
        Treble: [-1, -1, 0, 3, 5],
    });
    const DEFAULTS = Object.freeze({ equalizerEnabled: false, bands: [0, 0, 0, 0, 0], normalizationEnabled: false });
    const clamp = (value, min, max) => Math.min(max, Math.max(min, value));

    function normalizeSettings(value) {
        const source = value && typeof value === "object" ? value : {};
        const bands = Array.isArray(source.bands) ? source.bands : DEFAULTS.bands;
        return {
            equalizerEnabled: source.equalizerEnabled === true,
            bands: FREQUENCIES.map((_, index) => {
                const band = Number(bands[index]);
                return Number.isFinite(band) ? clamp(band, -12, 12) : 0;
            }),
            normalizationEnabled: source.normalizationEnabled === true,
        };
    }

    function createController(mediaElement, {
        contextFactory = () => {
            const Context = globalThis.AudioContext || globalThis.webkitAudioContext;
            return Context ? new Context() : null;
        },
        requestFrame = callback => (globalThis.requestAnimationFrame || (fn => setTimeout(fn, 100)))(callback),
        onStatus = () => {},
    } = {}) {
        let context = null;
        let mediaSource = null;
        let analyser = null;
        let normalizer = null;
        let compressor = null;
        let filters = [];
        let meterSamples = null;
        let settings = normalizeSettings(DEFAULTS);
        let connected = false;
        let tickPending = false;
        let unavailable = false;
        const snapshot = () => ({
            supported: connected,
            equalizerEnabled: settings.equalizerEnabled,
            bands: settings.bands.slice(),
            normalizationEnabled: settings.normalizationEnabled,
            normalizationGain: normalizer?.gain?.value ?? 1,
        });

        function setParam(param, value) {
            if (!param) return;
            if (context?.state === "running" && typeof param.setTargetAtTime === "function") {
                param.setTargetAtTime(value, context.currentTime, 0.08);
            } else {
                param.value = value;
            }
        }

        function applySettings() {
            filters.forEach((filter, index) => {
                const frequency = FREQUENCIES[index];
                const belowNyquist = !context || frequency < context.sampleRate / 2;
                setParam(filter.gain, settings.equalizerEnabled && belowNyquist ? settings.bands[index] : 0);
            });
            if (normalizer && !settings.normalizationEnabled) setParam(normalizer.gain, 1);
            if (compressor) compressor.threshold.value = settings.normalizationEnabled || settings.equalizerEnabled ? -1 : 0;
        }

        async function unlock() {
            if (unavailable) return false;
            if (!connected) {
                try {
                    context = contextFactory();
                    if (!context?.createMediaElementSource || !context?.createBiquadFilter || !context?.createAnalyser || !context?.createGain) {
                        unavailable = true;
                        onStatus("Audio effects are unavailable in this browser; regular playback is unaffected.");
                        return false;
                    }
                    mediaSource = context.createMediaElementSource(mediaElement);
                    filters = FREQUENCIES.map(frequency => {
                        const filter = context.createBiquadFilter();
                        filter.type = "peaking";
                        filter.frequency.value = frequency;
                        filter.Q.value = 1;
                        return filter;
                    });
                    analyser = context.createAnalyser();
                    analyser.fftSize = 2048;
                    meterSamples = new Float32Array(analyser.fftSize);
                    normalizer = context.createGain();
                    compressor = context.createDynamicsCompressor ? context.createDynamicsCompressor() : null;
                    if (compressor) {
                        compressor.knee.value = 0;
                        compressor.ratio.value = 20;
                        compressor.attack.value = 0.003;
                        compressor.release.value = 0.12;
                    }
                    let previous = mediaSource;
                    for (const filter of filters) { previous.connect(filter); previous = filter; }
                    previous.connect(analyser);
                    analyser.connect(normalizer);
                    if (compressor) { normalizer.connect(compressor); compressor.connect(context.destination); }
                    else normalizer.connect(context.destination);
                    connected = true;
                    applySettings();
                } catch (error) {
                    unavailable = true;
                    try { mediaSource?.connect(context?.destination); } catch (_) {}
                    filters = [];
                    analyser = null;
                    normalizer = null;
                    compressor = null;
                    meterSamples = null;
                    onStatus("Audio effects could not start in this browser; regular playback is unaffected.");
                    return false;
                }
            }
            try {
                if (context.state !== "running") await context.resume();
                applySettings();
                scheduleNormalization();
                onStatus("Equalizer and volume normalization are ready for this browser.");
                return true;
            } catch (_) {
                onStatus("Press Play again to enable browser audio effects.");
                return false;
            }
        }

        function scheduleNormalization() {
            if (tickPending || !connected || !settings.normalizationEnabled || mediaElement.paused || mediaElement.ended) return;
            tickPending = true;
            requestFrame(() => {
                tickPending = false;
                if (!connected || !settings.normalizationEnabled || mediaElement.paused || mediaElement.ended) return;
                const samples = meterSamples;
                if (!samples) return;
                if (typeof analyser.getFloatTimeDomainData === "function") analyser.getFloatTimeDomainData(samples);
                else {
                    const bytes = new Uint8Array(analyser.fftSize);
                    analyser.getByteTimeDomainData(bytes);
                    for (let index = 0; index < bytes.length; index++) samples[index] = (bytes[index] - 128) / 128;
                }
                let sum = 0;
                for (const sample of samples) sum += sample * sample;
                const measuredRms = Math.sqrt(sum / samples.length);
                const masterVolume = clamp(Number(mediaElement.volume) || 0, 0, 1);
                const sourceRms = measuredRms / Math.max(masterVolume, 0.001);
                if (sourceRms > 0.001) {
                    const targetRms = Math.pow(10, -18 / 20);
                    setParam(normalizer.gain, clamp(targetRms / sourceRms, 0.25, 4));
                }
                scheduleNormalization();
            });
        }

        mediaElement.addEventListener?.("play", scheduleNormalization);
        mediaElement.addEventListener?.("ended", () => { if (normalizer) setParam(normalizer.gain, 1); });

        return {
            unlock,
            settings: () => ({ ...settings, bands: settings.bands.slice() }),
            setSettings(value) { settings = normalizeSettings(value); applySettings(); if (settings.normalizationEnabled) scheduleNormalization(); },
            snapshot,
            normalizeSettings,
        };
    }

    return { FREQUENCIES, PRESETS, DEFAULTS, normalizeSettings, createController };
});
