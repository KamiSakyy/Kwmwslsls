import { useCallback, useEffect, useRef, useState } from "react";
import { RoundRenderer, computeCrop } from "./lib/roundRenderer";

type Source = "none" | "file" | "camera";
interface Result {
  url: string;
  blob: Blob;
  ext: string;
  size: number;
}
interface Exp {
  kind: "file" | "camera";
  startedAt: number;
  finish: () => void;
  done: boolean;
}

const MAX_SEC = 60;
const ACCENT = "#5eb5f7";

const fmt = (s: number) => {
  s = Math.max(0, s);
  const m = Math.floor(s / 60);
  const sec = Math.floor(s % 60);
  return `${m}:${sec.toString().padStart(2, "0")}`;
};

function pickMime() {
  const list = [
    "video/mp4;codecs=avc1.42E01E,mp4a.40.2",
    "video/mp4;codecs=avc1,mp4a.40.2",
    "video/mp4",
    "video/webm;codecs=h264,opus",
    "video/webm;codecs=vp9,opus",
    "video/webm;codecs=vp8,opus",
    "video/webm",
  ];
  for (const m of list) {
    if (typeof MediaRecorder !== "undefined" && MediaRecorder.isTypeSupported(m)) return m;
  }
  return "";
}

/* ---------- иконки ---------- */
const Ic = ({ d, className = "w-6 h-6" }: { d: string; className?: string }) => (
  <svg viewBox="0 0 24 24" className={className} fill="currentColor" aria-hidden>
    <path d={d} />
  </svg>
);
const ICONS = {
  gallery:
    "M19 3H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2zM8.5 13.5l2.5 3 3.5-4.5 4.5 6H5l3.5-4.5z",
  camera:
    "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4zM9 2 7.2 4H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2h-3.2L15 2H9zm3 15a5 5 0 1 1 0-10 5 5 0 0 1 0 10z",
  play: "M8 5v14l11-7z",
  pause: "M6 19h4V5H6v14zm8-14v14h4V5h-4z",
  flip: "M20 4h-3.2L15 2H9L7.2 4H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zm-8 13a5 5 0 0 1-4.6-3H9l-3-3-3 3h1.9A7 7 0 0 0 12 19v-2zm0-10a5 5 0 0 1 4.6 3H15l3 3 3-3h-1.9A7 7 0 0 0 12 5v2z",
  download: "M5 20h14v-2H5v2zM19 9h-4V3H9v6H5l7 7 7-7z",
  share:
    "M18 16.1c-.8 0-1.5.3-2 .8l-7.1-4.2c.1-.2.1-.5.1-.7s0-.5-.1-.7L16 7.2c.5.5 1.2.8 2 .8a3 3 0 1 0-3-3c0 .2 0 .5.1.7L8 9.8A3 3 0 1 0 6 15c.8 0 1.5-.3 2-.8l7.1 4.2c-.1.2-.1.4-.1.6a2.9 2.9 0 1 0 3-2.9z",
  back: "M20 11H7.8l5.6-5.6L12 4l-8 8 8 8 1.4-1.4L7.8 13H20v-2z",
  close: "M19 6.4 17.6 5 12 10.6 6.4 5 5 6.4l5.6 5.6L5 17.6 6.4 19l5.6-5.6 5.6 5.6 1.4-1.4-5.6-5.6z",
};

function Toggle({ on, onChange }: { on: boolean; onChange: (v: boolean) => void }) {
  return (
    <button
      role="switch"
      aria-checked={on}
      onClick={() => onChange(!on)}
      className="relative h-6 w-11 shrink-0 rounded-full transition-colors"
      style={{ background: on ? ACCENT : "#3a4856" }}
    >
      <span
        className="absolute top-0.5 h-5 w-5 rounded-full bg-white shadow transition-all"
        style={{ left: on ? 22 : 2 }}
      />
    </button>
  );
}

function Seg<T extends string | number>({
  value,
  options,
  onChange,
}: {
  value: T;
  options: { v: T; label: string }[];
  onChange: (v: T) => void;
}) {
  return (
    <div className="flex rounded-xl bg-[#0e1621] p-0.5">
      {options.map((o) => (
        <button
          key={String(o.v)}
          onClick={() => onChange(o.v)}
          className="rounded-[10px] px-3 py-1.5 text-sm font-medium transition-colors"
          style={{
            background: o.v === value ? ACCENT : "transparent",
            color: o.v === value ? "#0e1621" : "#8fa1b3",
          }}
        >
          {o.label}
        </button>
      ))}
    </div>
  );
}

function Row({ title, sub, children }: { title: string; sub?: string; children: React.ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-3 px-4 py-3">
      <div className="min-w-0">
        <div className="text-[15px]">{title}</div>
        {sub && <div className="text-xs text-[#6d7f8f]">{sub}</div>}
      </div>
      {children}
    </div>
  );
}

export default function App() {
  const rrRef = useRef<RoundRenderer | null>(null);
  if (!rrRef.current) rrRef.current = new RoundRenderer(480);
  const rr = rrRef.current;

  const hostRef = useRef<HTMLDivElement>(null);
  const fileVid = useRef<HTMLVideoElement>(null);
  const camVid = useRef<HTMLVideoElement>(null);
  const fileInput = useRef<HTMLInputElement>(null);
  const camStream = useRef<MediaStream | null>(null);
  const audio = useRef<{
    ac: AudioContext;
    dest: MediaStreamAudioDestinationNode;
    gain: GainNode;
  } | null>(null);
  const expRef = useRef<Exp | null>(null);

  const [source, setSource] = useState<Source>("none");
  const [duration, setDuration] = useState(0);
  const [trimStart, setTrimStart] = useState(0);
  const [trimEnd, setTrimEnd] = useState(0);
  const [crop, setCrop] = useState({ zoom: 1, panX: 0, panY: 0 });
  const [mirror, setMirror] = useState(false);
  const [size, setSize] = useState<360 | 480>(480);
  const [watermark, setWatermark] = useState(true);
  const [chatView, setChatView] = useState(false);
  const [playing, setPlaying] = useState(false);
  const [facing, setFacing] = useState<"user" | "environment">("user");
  const [busy, setBusy] = useState<null | "file" | "camera">(null);
  const [progress, setProgress] = useState(0);
  const [elapsed, setElapsed] = useState(0);
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState<string | null>(null);

  // актуальные параметры для цикла отрисовки
  const P = useRef({ source, crop, mirror, watermark, trimStart, trimEnd });
  P.current = { source, crop, mirror, watermark, trimStart, trimEnd };

  /* canvas в DOM */
  useEffect(() => {
    const host = hostRef.current!;
    rr.canvas.className = "block h-full w-full";
    host.appendChild(rr.canvas);
    return () => {
      if (rr.canvas.parentNode === host) host.removeChild(rr.canvas);
    };
  }, [rr]);

  useEffect(() => {
    void rr.setSize(size);
  }, [size, rr]);

  /* главный цикл */
  useEffect(() => {
    let raf = 0;
    let lastUi = 0;
    const loop = () => {
      raf = requestAnimationFrame(loop);
      const p = P.current;
      const v = p.source === "camera" ? camVid.current : p.source === "file" ? fileVid.current : null;
      const now = performance.now();
      const ex = expRef.current;
      const c = { ...p.crop, mirror: p.mirror };
      if (v && v.readyState >= 2 && v.videoWidth > 0) {
        let wmT = now;
        if (ex?.kind === "file") wmT = (v.currentTime - p.trimStart) * 1000;
        else if (ex?.kind === "camera") wmT = now - ex.startedAt;
        else if (p.source === "file" && !v.paused && v.currentTime >= p.trimEnd) {
          v.currentTime = p.trimStart;
        }
        rr.draw(v, v.videoWidth, v.videoHeight, c, now, wmT, p.watermark);
      } else {
        rr.draw(null, 0, 0, c, now, now, p.watermark);
      }

      if (ex && !ex.done) {
        if (ex.kind === "file" && v) {
          const len = Math.max(0.1, p.trimEnd - p.trimStart);
          const f = (v.currentTime - p.trimStart) / len;
          if (now - lastUi > 100) {
            lastUi = now;
            setProgress(Math.min(1, Math.max(0, f)));
          }
          if (v.currentTime >= p.trimEnd - 0.03 || v.ended) ex.finish();
        } else if (ex.kind === "camera") {
          const sec = (now - ex.startedAt) / 1000;
          if (now - lastUi > 100) {
            lastUi = now;
            setProgress(Math.min(1, sec / MAX_SEC));
            setElapsed(sec);
          }
          if (sec >= MAX_SEC) ex.finish();
        }
      }
    };
    raf = requestAnimationFrame(loop);
    return () => cancelAnimationFrame(raf);
  }, [rr]);

  /* ---------- камера ---------- */
  const stopCamera = useCallback(() => {
    camStream.current?.getTracks().forEach((t) => t.stop());
    camStream.current = null;
    if (camVid.current) camVid.current.srcObject = null;
  }, []);

  const startCamera = useCallback(
    async (face: "user" | "environment") => {
      setError(null);
      try {
        stopCamera();
        const stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: face, width: { ideal: 1280 }, height: { ideal: 720 } },
          audio: { echoCancellation: true, noiseSuppression: true },
        });
        camStream.current = stream;
        const v = camVid.current!;
        v.srcObject = stream;
        v.muted = true;
        await v.play();
        fileVid.current?.pause();
        setSource("camera");
        setFacing(face);
        setMirror(face === "user");
        setCrop({ zoom: 1, panX: 0, panY: 0 });
        rr.resetTemporal();
      } catch {
        setError("Нет доступа к камере или микрофону. Разрешите доступ в настройках браузера.");
      }
    },
    [rr, stopCamera]
  );

  useEffect(() => () => stopCamera(), [stopCamera]);

  /* ---------- файл ---------- */
  const onPickFile = (f: File | undefined) => {
    if (!f) return;
    setError(null);
    setResult(null);
    stopCamera();
    const v = fileVid.current!;
    const url = URL.createObjectURL(f);
    const old = v.dataset.url;
    v.src = url;
    v.dataset.url = url;
    if (old) URL.revokeObjectURL(old);
    v.onloadedmetadata = () => {
      const d = v.duration || 0;
      setDuration(d);
      setTrimStart(0);
      setTrimEnd(Math.min(d, MAX_SEC));
      setCrop({ zoom: 1, panX: 0, panY: 0 });
      setMirror(false);
      setSource("file");
      v.currentTime = 0.01;
      rr.resetTemporal();
    };
    v.onerror = () => setError("Не удалось открыть это видео. Попробуйте другой файл.");
  };

  const ensureAudio = () => {
    if (!audio.current) {
      const ac = new AudioContext();
      const src = ac.createMediaElementSource(fileVid.current!);
      const dest = ac.createMediaStreamDestination();
      const gain = ac.createGain();
      src.connect(dest);
      src.connect(gain);
      gain.connect(ac.destination);
      audio.current = { ac, dest, gain };
    }
    void audio.current.ac.resume();
    return audio.current;
  };

  const togglePlay = () => {
    const v = fileVid.current;
    if (!v || source !== "file" || busy) return;
    if (v.paused) {
      try {
        ensureAudio();
      } catch {
        /* ignore */
      }
      if (v.currentTime < trimStart || v.currentTime >= trimEnd - 0.05) v.currentTime = trimStart;
      void v.play();
    } else v.pause();
  };

  const minLen = Math.min(0.5, duration);
  const seek = (t: number) => {
    const v = fileVid.current;
    if (v) v.currentTime = t;
  };
  const onStart = (val: number) => {
    val = Math.min(val, trimEnd - minLen);
    let end = trimEnd;
    if (end - val > MAX_SEC) end = val + MAX_SEC;
    setTrimStart(val);
    setTrimEnd(end);
    seek(val);
  };
  const onEnd = (val: number) => {
    val = Math.max(val, trimStart + minLen);
    let start = trimStart;
    if (val - start > MAX_SEC) start = val - MAX_SEC;
    setTrimEnd(val);
    setTrimStart(start);
    seek(Math.max(start, val - 0.05));
  };

  /* ---------- запись ---------- */
  const makeRecorder = (audioTracks: MediaStreamTrack[]) => {
    const stream = rr.canvas.captureStream(30);
    audioTracks.forEach((t) => stream.addTrack(t));
    const mime = pickMime();
    const rec = new MediaRecorder(stream, {
      ...(mime ? { mimeType: mime } : {}),
      videoBitsPerSecond: size === 480 ? 2_000_000 : 1_300_000,
      audioBitsPerSecond: 96_000,
    });
    const chunks: Blob[] = [];
    rec.ondataavailable = (e) => e.data.size && chunks.push(e.data);
    return { rec, chunks, mime: rec.mimeType || mime || "video/webm" };
  };

  const finishWith = (chunks: Blob[], mime: string) => {
    const type = mime.split(";")[0];
    const blob = new Blob(chunks, { type });
    const ext = type.includes("mp4") ? "mp4" : "webm";
    setResult({ url: URL.createObjectURL(blob), blob, ext, size });
    setBusy(null);
    setProgress(0);
    setElapsed(0);
    expRef.current = null;
  };

  const startFileExport = async () => {
    const v = fileVid.current!;
    if (!v || busy || typeof MediaRecorder === "undefined") {
      setError("Этот браузер не поддерживает запись видео. Откройте сайт в Chrome на Android.");
      return;
    }
    setError(null);
    setBusy("file");
    setProgress(0);
    v.pause();
    let a: ReturnType<typeof ensureAudio> | null = null;
    try {
      a = ensureAudio();
      a.gain.gain.value = 0;
    } catch {
      a = null;
    }
    v.currentTime = trimStart;
    await new Promise<void>((res) => {
      const h = () => {
        v.removeEventListener("seeked", h);
        res();
      };
      v.addEventListener("seeked", h);
      setTimeout(h, 800);
    });
    rr.resetTemporal();
    const { rec, chunks, mime } = makeRecorder(a ? a.dest.stream.getAudioTracks() : []);
    const ex: Exp = {
      kind: "file",
      startedAt: performance.now(),
      done: false,
      finish: () => {
        if (ex.done) return;
        ex.done = true;
        v.pause();
        if (a) a.gain.gain.value = 1;
        if (rec.state !== "inactive") rec.stop();
      },
    };
    rec.onstop = () => finishWith(chunks, mime);
    expRef.current = ex;
    rec.start(500);
    try {
      await v.play();
    } catch {
      ex.finish();
    }
  };

  const toggleCameraRecord = () => {
    const ex = expRef.current;
    if (ex && ex.kind === "camera") {
      ex.finish();
      return;
    }
    if (!camStream.current || typeof MediaRecorder === "undefined") return;
    setError(null);
    setBusy("camera");
    setProgress(0);
    setElapsed(0);
    rr.resetTemporal();
    const { rec, chunks, mime } = makeRecorder(camStream.current.getAudioTracks());
    const e: Exp = {
      kind: "camera",
      startedAt: performance.now(),
      done: false,
      finish: () => {
        if (e.done) return;
        e.done = true;
        if (rec.state !== "inactive") rec.stop();
      },
    };
    rec.onstop = () => finishWith(chunks, mime);
    expRef.current = e;
    rec.start(500);
  };

  const cancelExport = () => {
    const ex = expRef.current;
    if (!ex) return;
    ex.done = true;
    fileVid.current?.pause();
    if (audio.current) audio.current.gain.gain.value = 1;
    expRef.current = null;
    setBusy(null);
    setProgress(0);
    setElapsed(0);
  };

  /* ---------- жесты на превью ---------- */
  const pts = useRef(new Map<number, { x: number; y: number }>());
  const gest = useRef({ moved: 0, dist: 0 });

  const activeVideo = () => (source === "camera" ? camVid.current : fileVid.current);

  const onPD = (e: React.PointerEvent<HTMLDivElement>) => {
    e.currentTarget.setPointerCapture(e.pointerId);
    pts.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
    if (pts.current.size === 1) gest.current.moved = 0;
    if (pts.current.size === 2) {
      const [a, b] = [...pts.current.values()];
      gest.current.dist = Math.hypot(a.x - b.x, a.y - b.y);
      gest.current.moved = 99;
    }
  };
  const onPM = (e: React.PointerEvent<HTMLDivElement>) => {
    const prev = pts.current.get(e.pointerId);
    if (!prev) return;
    const cur = { x: e.clientX, y: e.clientY };
    pts.current.set(e.pointerId, cur);
    const v = activeVideo();
    if (!v || !v.videoWidth || source === "none") return;
    if (pts.current.size === 1) {
      const dx = cur.x - prev.x;
      const dy = cur.y - prev.y;
      gest.current.moved += Math.hypot(dx, dy);
      const rect = e.currentTarget.getBoundingClientRect();
      setCrop((c) => {
        const k = computeCrop(v.videoWidth, v.videoHeight, c);
        const sc = k.side / rect.width;
        let { panX, panY } = c;
        const sgn = mirror ? -1 : 1;
        if (k.slackX > 1) panX = Math.max(-1, Math.min(1, panX - (dx * sgn * sc) / (k.slackX / 2)));
        if (k.slackY > 1) panY = Math.max(-1, Math.min(1, panY - (dy * sc) / (k.slackY / 2)));
        return { ...c, panX, panY };
      });
    } else if (pts.current.size === 2) {
      const [a, b] = [...pts.current.values()];
      const d = Math.hypot(a.x - b.x, a.y - b.y);
      if (gest.current.dist > 0) {
        const f = d / gest.current.dist;
        setCrop((c) => ({ ...c, zoom: Math.max(1, Math.min(4, c.zoom * f)) }));
      }
      gest.current.dist = d;
    }
  };
  const onPU = (e: React.PointerEvent<HTMLDivElement>) => {
    pts.current.delete(e.pointerId);
    if (pts.current.size === 0 && gest.current.moved < 8 && e.type === "pointerup") togglePlay();
  };

  /* ---------- результат ---------- */
  const fileName = result ? `krugochek_${result.size}.${result.ext}` : "";
  const share = async () => {
    if (!result) return;
    const f = new File([result.blob], fileName, { type: result.blob.type });
    try {
      if (navigator.canShare?.({ files: [f] })) {
        await navigator.share({ files: [f], title: "Кружочек" });
        return;
      }
    } catch {
      return;
    }
    download();
  };
  const download = () => {
    if (!result) return;
    const a = document.createElement("a");
    a.href = result.url;
    a.download = fileName;
    document.body.appendChild(a);
    a.click();
    a.remove();
  };
  const closeResult = () => {
    if (result) URL.revokeObjectURL(result.url);
    setResult(null);
  };

  const resetAll = () => {
    cancelExport();
    closeResult();
    stopCamera();
    fileVid.current?.pause();
    setSource("none");
  };

  /* ---------- UI ---------- */
  const circle = chatView;
  const ringR = 49;
  const ringLen = 2 * Math.PI * ringR;
  const recording = busy === "camera";

  return (
    <div className="flex min-h-dvh justify-center bg-[#0e1621] text-white" style={{ WebkitTapHighlightColor: "transparent" }}>
      <div className="flex w-full max-w-md flex-col">
        {/* app bar */}
        <header className="sticky top-0 z-20 flex items-center gap-3 bg-[#17212b] px-4 py-3 shadow-lg shadow-black/30">
          {source !== "none" || result ? (
            <button onClick={resetAll} className="-ml-1 rounded-full p-1.5 active:bg-white/10" aria-label="Назад">
              <Ic d={ICONS.back} />
            </button>
          ) : (
            <div
              className="flex h-9 w-9 items-center justify-center rounded-full"
              style={{ background: "linear-gradient(135deg,#37aee2,#1e96c8)" }}
            >
              <svg viewBox="0 0 24 24" className="h-5 w-5 -translate-x-px" fill="#fff">
                <path d="M21.5 3.3 2.7 10.6c-1 .4-1 1.1-.2 1.3l4.8 1.5 1.9 5.8c.2.6.4.8.9.8s.6-.2.9-.5l2.3-2.2 4.8 3.5c.9.5 1.5.2 1.7-.8l3-14.3c.3-1.2-.4-1.7-1.3-1.4zM8.4 13.2l9.8-6.2c.5-.3.9-.1.5.2l-8.1 7.3-.3 3.4-1.9-4.7z" />
              </svg>
            </div>
          )}
          <div className="min-w-0 flex-1">
            <h1 className="truncate text-lg font-medium leading-tight">Кружочки для Telegram</h1>
            <p className="truncate text-xs text-[#6d7f8f]">
              {recording
                ? `Запись ${fmt(elapsed)} / ${fmt(MAX_SEC)}`
                : busy === "file"
                  ? "Создаём кружок…"
                  : "Рендер как в Telegram для Android"}
            </p>
          </div>
        </header>

        <main className="flex-1 space-y-4 px-4 pb-28 pt-4">
          {/* ---------- результат ---------- */}
          {result && (
            <section className="space-y-4">
              <div
                className={`relative mx-auto aspect-square w-full overflow-hidden bg-black ${circle ? "rounded-full" : "rounded-sm"}`}
              >
                <video
                  key={result.url}
                  src={result.url}
                  className="h-full w-full object-cover"
                  autoPlay
                  loop
                  playsInline
                  controls={!circle}
                />
              </div>
              <div className="flex justify-center">
                <Seg
                  value={circle ? "c" : "s"}
                  onChange={(v) => setChatView(v === "c")}
                  options={[
                    { v: "s", label: "Файл" },
                    { v: "c", label: "В чате" },
                  ]}
                />
              </div>
              <div className="rounded-2xl bg-[#17212b] px-4 py-3 text-sm text-[#8fa1b3]">
                Готово: {result.size}×{result.size}, {result.ext.toUpperCase()},{" "}
                {(result.blob.size / 1024 / 1024).toFixed(1)} МБ. Нажмите «Поделиться» и выберите Telegram — или
                сохраните файл и отправьте как видеосообщение.
              </div>
              <div className="grid grid-cols-2 gap-3">
                <button
                  onClick={share}
                  className="flex items-center justify-center gap-2 rounded-2xl py-3.5 font-medium text-[#0e1621] active:opacity-80"
                  style={{ background: ACCENT }}
                >
                  <Ic d={ICONS.share} className="h-5 w-5" /> Поделиться
                </button>
                <button
                  onClick={download}
                  className="flex items-center justify-center gap-2 rounded-2xl bg-[#17212b] py-3.5 font-medium active:bg-[#202d3a]"
                >
                  <Ic d={ICONS.download} className="h-5 w-5" /> Скачать
                </button>
              </div>
              <button
                onClick={closeResult}
                className="w-full rounded-2xl border border-[#2b3947] py-3 text-[#8fa1b3] active:bg-white/5"
              >
                Изменить и пересоздать
              </button>
            </section>
          )}

          {/* ---------- редактор ---------- */}
          <section className={result ? "hidden" : "space-y-4"}>
            <div className="relative mx-auto w-full">
              <div
                className={`relative aspect-square w-full touch-none select-none overflow-hidden bg-black ${
                  circle ? "rounded-full" : "rounded-sm"
                }`}
                onPointerDown={onPD}
                onPointerMove={onPM}
                onPointerUp={onPU}
                onPointerCancel={onPU}
              >
                <div ref={hostRef} className="h-full w-full" />
                {source === "file" && !playing && !busy && (
                  <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
                    <div className="flex h-16 w-16 items-center justify-center rounded-full bg-black/45 backdrop-blur-sm">
                      <Ic d={ICONS.play} className="h-8 w-8" />
                    </div>
                  </div>
                )}
              </div>
              {circle && busy && (
                <svg viewBox="0 0 100 100" className="pointer-events-none absolute inset-0 h-full w-full -rotate-90">
                  <circle
                    cx="50"
                    cy="50"
                    r={ringR}
                    fill="none"
                    stroke={recording ? "#ff4d4d" : ACCENT}
                    strokeWidth="1.6"
                    strokeLinecap="round"
                    strokeDasharray={ringLen}
                    strokeDashoffset={ringLen * (1 - progress)}
                  />
                </svg>
              )}
              {source === "camera" && (
                <button
                  onClick={() => void startCamera(facing === "user" ? "environment" : "user")}
                  disabled={!!busy}
                  className="absolute right-2 top-2 rounded-full bg-black/50 p-2.5 backdrop-blur-sm active:bg-black/70 disabled:opacity-40"
                  aria-label="Перевернуть камеру"
                >
                  <Ic d={ICONS.flip} className="h-5 w-5" />
                </button>
              )}
            </div>

            {busy && (
              <div className="h-1.5 w-full overflow-hidden rounded-full bg-[#17212b]">
                <div
                  className="h-full rounded-full transition-[width] duration-100"
                  style={{ width: `${progress * 100}%`, background: recording ? "#ff4d4d" : ACCENT }}
                />
              </div>
            )}

            {source === "none" && (
              <div className="space-y-3">
                <p className="text-center text-sm text-[#8fa1b3]">
                  Видео обрезается в круг с размытым затемнённым фоном, а в углах — анимированный самолётик и
                  надпись TELEGRAM — точь-в-точь как в круглых видео Telegram.
                </p>
                <div className="grid grid-cols-2 gap-3">
                  <button
                    onClick={() => fileInput.current?.click()}
                    className="flex flex-col items-center gap-2 rounded-2xl bg-[#17212b] py-5 active:bg-[#202d3a]"
                  >
                    <span style={{ color: ACCENT }}>
                      <Ic d={ICONS.gallery} className="h-8 w-8" />
                    </span>
                    <span className="font-medium">Из галереи</span>
                  </button>
                  <button
                    onClick={() => void startCamera("user")}
                    className="flex flex-col items-center gap-2 rounded-2xl bg-[#17212b] py-5 active:bg-[#202d3a]"
                  >
                    <span style={{ color: ACCENT }}>
                      <Ic d={ICONS.camera} className="h-8 w-8" />
                    </span>
                    <span className="font-medium">Снять на камеру</span>
                  </button>
                </div>
              </div>
            )}

            {source === "file" && (
              <>
                <div className="rounded-2xl bg-[#17212b] p-4">
                  <div className="mb-2 flex items-center justify-between text-sm">
                    <span className="text-[#8fa1b3]">Фрагмент</span>
                    <span>
                      {fmt(trimStart)} – {fmt(trimEnd)}{" "}
                      <span className="text-[#6d7f8f]">· {(trimEnd - trimStart).toFixed(1)} с</span>
                    </span>
                  </div>
                  <label className="text-xs text-[#6d7f8f]">Начало</label>
                  <input
                    type="range"
                    min={0}
                    max={duration || 1}
                    step={0.05}
                    value={trimStart}
                    disabled={!!busy}
                    onChange={(e) => onStart(+e.target.value)}
                    className="mb-2 block w-full"
                    style={{ accentColor: ACCENT }}
                  />
                  <label className="text-xs text-[#6d7f8f]">Конец (максимум 60 с)</label>
                  <input
                    type="range"
                    min={0}
                    max={duration || 1}
                    step={0.05}
                    value={trimEnd}
                    disabled={!!busy}
                    onChange={(e) => onEnd(+e.target.value)}
                    className="block w-full"
                    style={{ accentColor: ACCENT }}
                  />
                </div>
              </>
            )}

            {source !== "none" && (
              <div className="divide-y divide-[#0e1621] overflow-hidden rounded-2xl bg-[#17212b]">
                <div className="px-4 py-3">
                  <div className="mb-1 flex items-center justify-between">
                    <span className="text-[15px]">Масштаб кадра</span>
                    <button
                      className="text-sm"
                      style={{ color: ACCENT }}
                      onClick={() => setCrop({ zoom: 1, panX: 0, panY: 0 })}
                    >
                      Сбросить
                    </button>
                  </div>
                  <input
                    type="range"
                    min={1}
                    max={4}
                    step={0.01}
                    value={crop.zoom}
                    onChange={(e) => setCrop((c) => ({ ...c, zoom: +e.target.value }))}
                    className="block w-full"
                    style={{ accentColor: ACCENT }}
                  />
                  <p className="mt-1 text-xs text-[#6d7f8f]">Перетаскивайте кадр пальцем, щипок — масштаб.</p>
                </div>
                <Row title="Размер" sub="Как в Telegram: 480 или 360">
                  <Seg
                    value={size}
                    onChange={(v) => !busy && setSize(v)}
                    options={[
                      { v: 480, label: "480" },
                      { v: 360, label: "360" },
                    ]}
                  />
                </Row>
                <Row title="Зеркало">
                  <Toggle on={mirror} onChange={setMirror} />
                </Row>
                <Row title="Знак Telegram" sub="Самолётик и надпись TELEGRAM">
                  <Toggle on={watermark} onChange={setWatermark} />
                </Row>
                <Row title="Вид">
                  <Seg
                    value={circle ? "c" : "s"}
                    onChange={(v) => setChatView(v === "c")}
                    options={[
                      { v: "s", label: "Файл" },
                      { v: "c", label: "В чате" },
                    ]}
                  />
                </Row>
              </div>
            )}

            {error && (
              <div className="flex items-start gap-2 rounded-2xl bg-[#3b1d22] px-4 py-3 text-sm text-[#ff9d9d]">
                <span className="flex-1">{error}</span>
                <button onClick={() => setError(null)} aria-label="Закрыть">
                  <Ic d={ICONS.close} className="h-4 w-4" />
                </button>
              </div>
            )}

            <details className="rounded-2xl bg-[#17212b] px-4 py-3 text-sm text-[#8fa1b3]">
              <summary className="cursor-pointer select-none text-[15px] text-white">Как это сделано</summary>
              <div className="mt-2 space-y-2">
                <p>
                  Рендер перенесён из официального репозитория{" "}
                  <a
                    className="underline"
                    style={{ color: ACCENT }}
                    href="https://github.com/DrKLO/Telegram"
                    target="_blank"
                    rel="noreferrer"
                  >
                    DrKLO/Telegram
                  </a>{" "}
                  (Android): <code className="text-white">RoundVideoOverlayRenderer.java</code>.
                </p>
                <ul className="list-disc space-y-1 pl-5">
                  <li>Размер 480×480 / 360×360, маска круга радиусом R+2 px.</li>
                  <li>Фон вне круга: 48×48, Гаусс σ=1.75, яркость ×0.25, сглаживание по времени τ=280 мс.</li>
                  <li>
                    Самолётик — <code className="text-white">plane_logo_plain.json</code>, 27 кадров (кадр×2),
                    размер 20% кадра.
                  </li>
                  <li>
                    «TELEGRAM» — <code className="text-white">round_blur_overlay_text.png</code>, размер 372/1536
                    кадра, правый нижний угол.
                  </li>
                </ul>
                <p>Запись идёт в реальном времени: кружок на 10 секунд создаётся 10 секунд.</p>
              </div>
            </details>
          </section>
        </main>

        {/* нижняя панель действий */}
        {!result && source !== "none" && (
          <div className="fixed inset-x-0 bottom-0 z-30 flex justify-center bg-gradient-to-t from-[#0e1621] via-[#0e1621]/95 to-transparent px-4 pb-[max(1rem,env(safe-area-inset-bottom))] pt-6">
            <div className="w-full max-w-md">
              {source === "file" ? (
                busy ? (
                  <button
                    onClick={cancelExport}
                    className="w-full rounded-2xl bg-[#17212b] py-4 font-medium text-[#ff9d9d] active:bg-[#202d3a]"
                  >
                    Отмена · {Math.round(progress * 100)}%
                  </button>
                ) : (
                  <div className="flex gap-3">
                    <button
                      onClick={togglePlay}
                      className="flex h-14 w-14 shrink-0 items-center justify-center rounded-2xl bg-[#17212b] active:bg-[#202d3a]"
                      aria-label="Воспроизвести"
                    >
                      <Ic d={playing ? ICONS.pause : ICONS.play} />
                    </button>
                    <button
                      onClick={() => void startFileExport()}
                      className="h-14 flex-1 rounded-2xl text-base font-semibold text-[#0e1621] active:opacity-80"
                      style={{ background: ACCENT }}
                    >
                      Создать кружок
                    </button>
                  </div>
                )
              ) : (
                <div className="flex items-center justify-center">
                  <button
                    onClick={toggleCameraRecord}
                    className="flex h-[72px] w-[72px] items-center justify-center rounded-full border-4 border-white/80 active:scale-95"
                    aria-label={recording ? "Остановить запись" : "Начать запись"}
                  >
                    <span
                      className={`block bg-[#ff3b3b] transition-all ${recording ? "h-7 w-7 rounded-md" : "h-14 w-14 rounded-full"}`}
                    />
                  </button>
                </div>
              )}
            </div>
          </div>
        )}
      </div>

      {/* скрытые источники */}
      <video
        ref={fileVid}
        playsInline
        preload="auto"
        onPlay={() => setPlaying(true)}
        onPause={() => setPlaying(false)}
        className="pointer-events-none fixed left-0 top-0 h-px w-px opacity-0"
      />
      <video
        ref={camVid}
        playsInline
        muted
        className="pointer-events-none fixed left-0 top-0 h-px w-px opacity-0"
      />
      <input
        ref={fileInput}
        type="file"
        accept="video/*"
        className="hidden"
        onChange={(e) => {
          onPickFile(e.target.files?.[0]);
          e.target.value = "";
        }}
      />
    </div>
  );
}
