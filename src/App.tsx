import { useCallback, useEffect, useRef, useState } from 'react';
import { EyePhysics, type EyeRenderState } from './aura/eyePhysics';
import { PetAudioEngine } from './aura/petAudioEngine';
import { PetBrain } from './aura/petBrain';
import { PetHaptics } from './aura/petHaptics';
import {
  DEFAULT_PET_SETTINGS,
  DEFAULT_TARGET_POSE,
  EMPTY_VISION_SIGNAL,
  EYE_THEMES,
  type LabInteractionMode,
  type LabTargetMode,
  type PetSettings,
  type PetState,
  type VisionSignal,
} from './aura/petModels';
import { EyeCanvas } from './components/EyeCanvas';
import { SimulatorDrawer } from './components/SimulatorDrawer';

const STORAGE_KEY = 'auraeyes_web_settings_v2';

function loadSavedSettings(): PetSettings {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return DEFAULT_PET_SETTINGS;
    const parsed = JSON.parse(raw) as Partial<PetSettings> & { themeId?: string };
    const matchedTheme =
      EYE_THEMES.find((t) => t.id === parsed.themeId || t.id === parsed.theme?.id) ??
      EYE_THEMES[0];
    return {
      ...DEFAULT_PET_SETTINGS,
      ...parsed,
      theme: matchedTheme,
    };
  } catch {
    return DEFAULT_PET_SETTINGS;
  }
}

const INITIAL_RENDER_STATE: EyeRenderState = {
  ...DEFAULT_TARGET_POSE,
  leftHeightScale: 0.14,
  rightHeightScale: 0.14,
  leftWidthScale: 0.94,
  rightWidthScale: 0.94,
  cornerRadiusFactor: 0.5,
  leftUpperLid: 0.42,
  rightUpperLid: 0.42,
  glowIntensity: 0.52,
  highlightVisible: 0,
  breathingOffsetY: 0,
  breathingScale: 1,
  breathingPulse: 0.5,
  ambientPhase: 0,
};

function formatClock(date: Date): string {
  const hh = String(date.getHours()).padStart(2, '0');
  const mm = String(date.getMinutes()).padStart(2, '0');
  return `${hh}:${mm}`;
}

export default function App() {
  const [settings, setSettings] = useState<PetSettings>(() => loadSavedSettings());
  const [vision, setVision] = useState<VisionSignal>({ ...EMPTY_VISION_SIGNAL });
  const [petState, setPetState] = useState<PetState>('SLEEPING');
  const [hasAwakened, setHasAwakened] = useState(false);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [labInteractionMode, setLabInteractionMode] =
    useState<LabInteractionMode>('PET_TOUCH');
  const [labTargetMode, setLabTargetMode] = useState<LabTargetMode>('FACE');
  const [clockText, setClockText] = useState(() => formatClock(new Date()));
  const [minuteCounter, setMinuteCounter] = useState(() => new Date().getMinutes());

  const audioRef = useRef<PetAudioEngine | null>(null);
  const hapticsRef = useRef<PetHaptics | null>(null);
  const brainRef = useRef<PetBrain | null>(null);
  const physicsRef = useRef<EyePhysics | null>(null);
  const renderStateRef = useRef<EyeRenderState>(INITIAL_RENDER_STATE);
  const petStateRef = useRef<PetState>('SLEEPING');
  const lastAwakenedRef = useRef(false);

  const pointerDownRef = useRef(false);
  const pointerStartRef = useRef<{ x: number; y: number; time: number; moved: boolean }>({
    x: 0,
    y: 0,
    time: 0,
    moved: false,
  });
  const lastTapTimeRef = useRef(0);
  const singleTapTimerRef = useRef<number | null>(null);
  const stageRef = useRef<HTMLDivElement | null>(null);
  const visionRef = useRef(vision);
  visionRef.current = vision;

  if (!audioRef.current) {
    audioRef.current = new PetAudioEngine();
  }
  if (!hapticsRef.current) {
    hapticsRef.current = new PetHaptics();
  }
  if (!physicsRef.current) {
    physicsRef.current = new EyePhysics({
      ...DEFAULT_TARGET_POSE,
      leftHeightScale: 0.14,
      rightHeightScale: 0.14,
      leftWidthScale: 0.94,
      rightWidthScale: 0.94,
      cornerRadiusFactor: 0.5,
      leftUpperLid: 0.42,
      rightUpperLid: 0.42,
      glowIntensity: 0.52,
      highlightVisible: 0,
    });
  }
  if (!brainRef.current) {
    brainRef.current = new PetBrain(
      (event) => audioRef.current?.play(event),
      (event) => hapticsRef.current?.trigger(event)
    );
  }

  useEffect(() => {
    if (audioRef.current) audioRef.current.enabled = settings.soundEnabled;
    if (hapticsRef.current) hapticsRef.current.enabled = settings.hapticsEnabled;
    brainRef.current?.updateSettings(
      settings.idleSleepTimeoutSec,
      settings.flinchSensitivity
    );
    try {
      window.localStorage.setItem(
        STORAGE_KEY,
        JSON.stringify({ ...settings, themeId: settings.theme.id })
      );
    } catch {
      // Ignore restricted storage
    }
  }, [settings]);

  useEffect(() => {
    const id = window.setInterval(() => {
      const now = new Date();
      setClockText(formatClock(now));
      setMinuteCounter(now.getMinutes());
    }, 15000);
    return () => {
      window.clearInterval(id);
      if (singleTapTimerRef.current !== null) {
        window.clearTimeout(singleTapTimerRef.current);
      }
    };
  }, []);

  const handleFrame = useCallback((dt: number) => {
    const brain = brainRef.current;
    const physics = physicsRef.current;
    if (!brain || !physics) return;

    const snapshot = brain.step(dt);
    renderStateRef.current = physics.update(
      snapshot.targetPose,
      dt,
      snapshot.state === 'SLEEPING'
    );

    if (snapshot.state !== petStateRef.current) {
      petStateRef.current = snapshot.state;
      setPetState(snapshot.state);
    }
    if (snapshot.hasAwakened !== lastAwakenedRef.current) {
      lastAwakenedRef.current = snapshot.hasAwakened;
      setHasAwakened(snapshot.hasAwakened);
    }
  }, []);

  const getNormalizedCoords = (clientX: number, clientY: number) => {
    const rect = stageRef.current?.getBoundingClientRect();
    if (!rect || rect.width === 0 || rect.height === 0) return { nx: 0, ny: 0 };
    const nx = ((clientX - rect.left) / rect.width) * 2 - 1;
    const ny = ((clientY - rect.top) / rect.height) * 2 - 1;
    return {
      nx: Math.max(-1, Math.min(1, nx)),
      ny: Math.max(-1, Math.min(1, ny)),
    };
  };

  const applySimulatedDrag = (nx: number, ny: number) => {
    const curr = visionRef.current;
    const next: VisionSignal =
      labTargetMode === 'FACE'
        ? {
            ...curr,
            faceDetected: true,
            faceX: nx,
            faceY: ny,
            faceScale: Math.max(curr.faceScale, 0.35),
          }
        : {
            ...curr,
            handDetected: true,
            handX: nx,
            handY: ny,
            handScale: Math.max(curr.handScale, 0.32),
          };
    setVision(next);
    brainRef.current?.onVisionSignal(next);
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLDivElement>) => {
    audioRef.current?.unlock();
    const { nx, ny } = getNormalizedCoords(e.clientX, e.clientY);
    pointerDownRef.current = true;
    pointerStartRef.current = {
      x: e.clientX,
      y: e.clientY,
      time: performance.now(),
      moved: false,
    };
    if (labInteractionMode === 'SIMULATE_TRACKING') {
      applySimulatedDrag(nx, ny);
    } else {
      brainRef.current?.onTouchDown(nx, ny);
    }
    e.currentTarget.setPointerCapture?.(e.pointerId);
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!pointerDownRef.current) return;
    const dx = e.clientX - pointerStartRef.current.x;
    const dy = e.clientY - pointerStartRef.current.y;
    if (Math.hypot(dx, dy) > 10) {
      pointerStartRef.current.moved = true;
    }
    const { nx, ny } = getNormalizedCoords(e.clientX, e.clientY);
    if (labInteractionMode === 'SIMULATE_TRACKING') {
      applySimulatedDrag(nx, ny);
    } else {
      brainRef.current?.onTouchMove(nx, ny);
    }
  };

  const handlePointerUp = (e: React.PointerEvent<HTMLDivElement>) => {
    if (!pointerDownRef.current) return;
    pointerDownRef.current = false;
    brainRef.current?.onTouchUp();

    const elapsed = performance.now() - pointerStartRef.current.time;
    const wasTap = !pointerStartRef.current.moved && elapsed < 360;
    if (!wasTap) return;

    const { nx, ny } = getNormalizedCoords(e.clientX, e.clientY);
    if (!lastAwakenedRef.current || petStateRef.current === 'SLEEPING') {
      brainRef.current?.wakeUp();
      return;
    }

    const now = performance.now();
    if (now - lastTapTimeRef.current < 260) {
      if (singleTapTimerRef.current !== null) {
        window.clearTimeout(singleTapTimerRef.current);
        singleTapTimerRef.current = null;
      }
      lastTapTimeRef.current = 0;
      brainRef.current?.onDoubleTap();
    } else {
      lastTapTimeRef.current = now;
      singleTapTimerRef.current = window.setTimeout(() => {
        singleTapTimerRef.current = null;
        brainRef.current?.onTap(nx, ny);
      }, 220);
    }
  };

  const handleVisionChange = (next: VisionSignal) => {
    audioRef.current?.unlock();
    setVision(next);
    brainRef.current?.onVisionSignal(next);
  };

  const driftX = Math.round(Math.sin(minuteCounter * 0.45) * 18);
  const driftY = Math.round(Math.sin(minuteCounter * 0.27) * 8);

  const stageClassName =
    settings.orientationMode === 'portrait'
      ? 'relative h-[min(86vh,820px)] w-[min(92vw,390px)] overflow-hidden rounded-[36px] border border-[#232A36] bg-black shadow-[0_0_80px_rgba(0,0,0,0.9)]'
      : settings.orientationMode === 'landscape'
      ? 'relative h-[min(86vh,420px)] w-[min(94vw,860px)] overflow-hidden rounded-[32px] border border-[#232A36] bg-black shadow-[0_0_80px_rgba(0,0,0,0.9)]'
      : 'relative h-full w-full overflow-hidden bg-black';

  return (
    <main className="relative flex h-screen w-screen items-center justify-center overflow-hidden bg-[#000000] select-none touch-none">
      {settings.orientationMode !== 'full' && (
        <div aria-hidden="true" className="pointer-events-none absolute inset-0 bg-[#05070A]" />
      )}

      {/* Interactive OLED Eye Stage */}
      <div
        ref={stageRef}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerUp}
        onPointerCancel={handlePointerUp}
        className={stageClassName}
        style={{ cursor: hasAwakened ? 'pointer' : 'default' }}
      >
        <EyeCanvas
          renderStateRef={renderStateRef}
          petStateRef={petStateRef}
          theme={settings.theme}
          showGlossyHighlight={settings.showGlossyHighlight}
          onFrame={handleFrame}
        />

        {/* Ultra-dim OLED burn-in-safe Desk-Buddy Sleep Clock */}
        <div
          className={`pointer-events-none absolute inset-x-0 bottom-20 flex justify-center transition-opacity duration-700 ${
            petState === 'SLEEPING' && settings.sleepClockEnabled ? 'opacity-100' : 'opacity-0'
          }`}
          style={{ transform: `translate(${driftX}px, ${driftY}px)` }}
        >
          <span className="font-mono text-2xl tracking-[0.18em] text-[#2D3540]">{clockText}</span>
        </div>

        {/* Subtle "Tap to wake" caption */}
        <div
          className={`pointer-events-none absolute inset-x-0 bottom-10 flex justify-center transition-opacity duration-700 ${
            hasAwakened ? 'opacity-0' : 'opacity-100'
          }`}
        >
          <p className="animate-wake-breathe text-sm font-normal tracking-[0.18em] uppercase text-[#DDE7F5]">
            Tap to wake
          </p>
        </div>
      </div>

      {/* Optional Faint Top-Left Floating Telemetry Pill */}
      {settings.showDebugOverlay && (
        <div className="pointer-events-none fixed top-3.5 left-3.5 z-20 rounded-full border border-[#293342]/60 bg-[#0D1117]/70 px-2.5 py-1 font-mono text-[10px] text-[#E0E8F5]/85 backdrop-blur-md">
          {petState} • 60fps • L:{vision.ambientBrightness.toFixed(2)} •{' '}
          {vision.faceDetected ? 'F' : '-'}/{vision.handDetected ? 'H' : '-'}
        </div>
      )}

      {/* Collapsible 2-Tab Pet Settings & Lab Sheet */}
      <SimulatorDrawer
        expanded={drawerOpen}
        onExpandedChange={setDrawerOpen}
        petState={petState}
        settings={settings}
        onSettingsChange={setSettings}
        vision={vision}
        onVisionChange={handleVisionChange}
        labInteractionMode={labInteractionMode}
        labTargetMode={labTargetMode}
        onSetLabInteractionMode={setLabInteractionMode}
        onSetLabTargetMode={setLabTargetMode}
        onTriggerState={(target) => {
          audioRef.current?.unlock();
          brainRef.current?.triggerManualState(target);
        }}
        onTriggerLunge={() => {
          audioRef.current?.unlock();
          brainRef.current?.triggerLungeReflex();
        }}
        onWakeUp={() => {
          audioRef.current?.unlock();
          brainRef.current?.wakeUp();
        }}
        onSleep={() => {
          audioRef.current?.unlock();
          brainRef.current?.putToSleep();
        }}
      />
    </main>
  );
}
