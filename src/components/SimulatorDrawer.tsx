import { useState } from 'react';
import {
  Maximize2,
  Monitor,
  RotateCcw,
  SlidersHorizontal,
  Smartphone,
  Volume2,
  VolumeX,
  X,
  Zap,
} from 'lucide-react';
import {
  EMPTY_VISION_SIGNAL,
  EYE_THEMES,
  type EyeTheme,
  type LabInteractionMode,
  type LabTargetMode,
  type PetSettings,
  type PetState,
  type VisionSignal,
} from '../aura/petModels';

interface SimulatorDrawerProps {
  expanded: boolean;
  onExpandedChange: (expanded: boolean) => void;
  petState: PetState;
  settings: PetSettings;
  onSettingsChange: (next: PetSettings) => void;
  vision: VisionSignal;
  onVisionChange: (next: VisionSignal) => void;
  labInteractionMode: LabInteractionMode;
  labTargetMode: LabTargetMode;
  onSetLabInteractionMode: (mode: LabInteractionMode) => void;
  onSetLabTargetMode: (mode: LabTargetMode) => void;
  onTriggerState: (state: PetState) => void;
  onTriggerLunge: () => void;
  onWakeUp: () => void;
  onSleep: () => void;
}

const SLEEP_OPTIONS: Array<[number, string]> = [
  [25, '25s'],
  [60, '60s'],
  [180, '3m'],
  [0, 'Off'],
];

export function SimulatorDrawer({
  expanded,
  onExpandedChange,
  petState,
  settings,
  onSettingsChange,
  vision,
  onVisionChange,
  labInteractionMode,
  labTargetMode,
  onSetLabInteractionMode,
  onSetLabTargetMode,
  onTriggerState,
  onTriggerLunge,
  onWakeUp,
  onSleep,
}: SimulatorDrawerProps) {
  const [activeTab, setActiveTab] = useState<'pet' | 'lab'>('pet');
  const accent = settings.theme.primaryHex;

  const stop = (e: React.PointerEvent | React.MouseEvent) => {
    e.stopPropagation();
  };

  if (!expanded) {
    return (
      <div
        className="pointer-events-auto fixed top-3.5 right-3.5 z-30"
        onPointerDown={stop}
        onPointerUp={stop}
        onClick={stop}
      >
        <button
          type="button"
          onClick={() => onExpandedChange(true)}
          className="flex min-h-[36px] cursor-pointer items-center gap-1.5 rounded-full border border-[#293240]/60 bg-[#0B0E14]/65 px-3 py-1.5 text-[11px] font-medium tracking-wide text-[#DCE4F0]/85 backdrop-blur-md transition-colors hover:border-[#3A4354] hover:bg-[#121722]/90 hover:text-white"
        >
          <SlidersHorizontal className="h-3.5 w-3.5" style={{ color: accent }} />
          <span>Lab</span>
        </button>
      </div>
    );
  }

  return (
    <div
      className="pointer-events-auto fixed top-3.5 right-3.5 bottom-3.5 z-30 flex w-[min(336px,calc(100vw-1.75rem))] flex-col overflow-hidden rounded-2xl border border-[#252D3A] bg-[#0D1117]/94 text-[#E5ECF5] shadow-2xl backdrop-blur-xl"
      style={{ '--aura-accent': accent } as React.CSSProperties}
      onPointerDown={stop}
      onPointerUp={stop}
      onPointerMove={stop}
      onClick={stop}
    >
      {/* Header */}
      <div className="flex items-center justify-between px-4 pt-3 pb-2">
        <div>
          <h2 className="text-sm font-semibold tracking-tight text-white">AuraEyes</h2>
          <p className="font-mono text-[10px] uppercase tracking-wider" style={{ color: accent }}>
            {petState}
          </p>
        </div>
        <button
          type="button"
          onClick={() => onExpandedChange(false)}
          aria-label="Close sheet"
          className="flex h-8 w-8 cursor-pointer items-center justify-center rounded-lg text-[#9AA6BA] transition-colors hover:bg-[#1A212D] hover:text-white"
        >
          <X className="h-4 w-4" />
        </button>
      </div>

      {/* 2-Tab Selector */}
      <div className="mx-4 mb-2 flex gap-1 rounded-xl bg-[#151A23] p-1">
        <button
          type="button"
          onClick={() => setActiveTab('pet')}
          className="flex-1 cursor-pointer rounded-lg py-1.5 text-xs font-semibold transition-colors"
          style={{
            backgroundColor: activeTab === 'pet' ? `${accent}26` : 'transparent',
            color: activeTab === 'pet' ? accent : '#96A2B5',
          }}
        >
          Pet
        </button>
        <button
          type="button"
          onClick={() => setActiveTab('lab')}
          className="flex-1 cursor-pointer rounded-lg py-1.5 text-xs font-semibold transition-colors"
          style={{
            backgroundColor: activeTab === 'lab' ? `${accent}26` : 'transparent',
            color: activeTab === 'lab' ? accent : '#96A2B5',
          }}
        >
          Lab
        </button>
      </div>

      {/* Body */}
      <div className="flex-1 space-y-4 overflow-y-auto px-4 py-3">
        {activeTab === 'pet' ? (
          <>
            <ToggleRow
              label="Camera Tracking (Android)"
              checked={settings.cameraTrackingEnabled}
              accent={accent}
              onToggle={() =>
                onSettingsChange({
                  ...settings,
                  cameraTrackingEnabled: !settings.cameraTrackingEnabled,
                })
              }
            />

            <section>
              <h3 className="mb-2 font-mono text-[10px] font-semibold uppercase tracking-widest text-[#8C97AB]">
                Eye Theme
              </h3>
              <div className="flex items-center gap-2.5">
                {EYE_THEMES.map((theme: EyeTheme) => {
                  const selected = settings.theme.id === theme.id;
                  return (
                    <button
                      key={theme.id}
                      type="button"
                      onClick={() => onSettingsChange({ ...settings, theme })}
                      title={theme.displayName}
                      className="h-7 w-7 cursor-pointer rounded-full transition-transform hover:scale-105"
                      style={{
                        backgroundColor: theme.primaryHex,
                        boxShadow: selected ? '0 0 0 2.5px #ffffff' : 'none',
                      }}
                    />
                  );
                })}
              </div>
            </section>

            <SliderRow
              label="Tracking Sensitivity"
              value={settings.trackingSensitivity}
              min={0.2}
              max={1}
              step={0.05}
              onChange={(trackingSensitivity) =>
                onSettingsChange({ ...settings, trackingSensitivity })
              }
            />

            <SliderRow
              label="Flinch Sensitivity"
              value={settings.flinchSensitivity}
              min={0.2}
              max={1}
              step={0.05}
              onChange={(flinchSensitivity) =>
                onSettingsChange({ ...settings, flinchSensitivity })
              }
            />

            <section>
              <h3 className="mb-1.5 font-mono text-[10px] font-semibold uppercase tracking-widest text-[#8C97AB]">
                Sleep Timeout
              </h3>
              <div className="grid grid-cols-4 gap-1.5">
                {SLEEP_OPTIONS.map(([sec, label]) => {
                  const active = settings.idleSleepTimeoutSec === sec;
                  return (
                    <button
                      key={label}
                      type="button"
                      onClick={() =>
                        onSettingsChange({ ...settings, idleSleepTimeoutSec: sec })
                      }
                      className="cursor-pointer rounded-lg py-1.5 text-[11px] font-medium transition-colors"
                      style={{
                        backgroundColor: active ? accent : '#19202B',
                        color: active ? '#000000' : '#C8D2E2',
                      }}
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
            </section>

            <section>
              <h3 className="mb-1.5 font-mono text-[10px] font-semibold uppercase tracking-widest text-[#8C97AB]">
                Preview Frame
              </h3>
              <div className="grid grid-cols-3 gap-1.5">
                {(
                  [
                    { id: 'full', label: 'Full', icon: Maximize2 },
                    { id: 'portrait', label: 'Portrait', icon: Smartphone },
                    { id: 'landscape', label: 'Landscape', icon: Monitor },
                  ] as const
                ).map(({ id, label, icon: Icon }) => {
                  const active = settings.orientationMode === id;
                  return (
                    <button
                      key={id}
                      type="button"
                      onClick={() => onSettingsChange({ ...settings, orientationMode: id })}
                      className="flex cursor-pointer items-center justify-center gap-1 rounded-lg border px-2 py-1.5 text-[11px] transition-colors"
                      style={{
                        borderColor: active ? accent : '#1F2633',
                        backgroundColor: active ? `${accent}18` : '#11161F',
                        color: active ? '#FFFFFF' : '#A9B4C7',
                      }}
                    >
                      <Icon className="h-3 w-3" />
                      <span>{label}</span>
                    </button>
                  );
                })}
              </div>
            </section>

            <div className="space-y-2.5 border-t border-[#1D2430] pt-3">
              <ToggleRow
                label="Sound (Web Audio Synth)"
                checked={settings.soundEnabled}
                accent={accent}
                icon={
                  settings.soundEnabled ? (
                    <Volume2 className="h-3.5 w-3.5" />
                  ) : (
                    <VolumeX className="h-3.5 w-3.5" />
                  )
                }
                onToggle={() =>
                  onSettingsChange({ ...settings, soundEnabled: !settings.soundEnabled })
                }
              />
              <ToggleRow
                label="Haptics"
                checked={settings.hapticsEnabled}
                accent={accent}
                onToggle={() =>
                  onSettingsChange({ ...settings, hapticsEnabled: !settings.hapticsEnabled })
                }
              />
              <ToggleRow
                label="Desk-Buddy Sleep Clock"
                checked={settings.sleepClockEnabled}
                accent={accent}
                onToggle={() =>
                  onSettingsChange({
                    ...settings,
                    sleepClockEnabled: !settings.sleepClockEnabled,
                  })
                }
              />
              <ToggleRow
                label="Glossy Highlight"
                checked={settings.showGlossyHighlight}
                accent={accent}
                onToggle={() =>
                  onSettingsChange({
                    ...settings,
                    showGlossyHighlight: !settings.showGlossyHighlight,
                  })
                }
              />
              <ToggleRow
                label="Show Live Telemetry Pill"
                checked={settings.showDebugOverlay}
                accent={accent}
                onToggle={() =>
                  onSettingsChange({
                    ...settings,
                    showDebugOverlay: !settings.showDebugOverlay,
                  })
                }
              />
            </div>

            <div className="rounded-xl border border-[#232C3B] bg-[#141A24] p-3">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-[#E7EDF7]">Android Vision Models</span>
                <span className="font-mono text-[10px] text-[#4DFFB8]">READY IN ANDROID</span>
              </div>
              <p className="mt-1 text-[11px] leading-relaxed text-[#9BA7BC]">
                In the native Android build, FaceDetector and HandLandmarker download once into offline storage and run locally via CameraX.
              </p>
            </div>
          </>
        ) : (
          <>
            <section>
              <h3 className="mb-1.5 font-mono text-[10px] font-semibold uppercase tracking-widest text-[#8C97AB]">
                Canvas Drag Mode
              </h3>
              <div className="grid grid-cols-2 gap-1.5 rounded-xl bg-[#151A23] p-1">
                <button
                  type="button"
                  onClick={() => onSetLabInteractionMode('PET_TOUCH')}
                  className="cursor-pointer rounded-lg py-1.5 text-[11px] font-semibold"
                  style={{
                    backgroundColor:
                      labInteractionMode === 'PET_TOUCH' ? `${accent}26` : 'transparent',
                    color: labInteractionMode === 'PET_TOUCH' ? accent : '#96A2B5',
                  }}
                >
                  Pet Touch
                </button>
                <button
                  type="button"
                  onClick={() => onSetLabInteractionMode('SIMULATE_TRACKING')}
                  className="cursor-pointer rounded-lg py-1.5 text-[11px] font-semibold"
                  style={{
                    backgroundColor:
                      labInteractionMode === 'SIMULATE_TRACKING' ? `${accent}26` : 'transparent',
                    color: labInteractionMode === 'SIMULATE_TRACKING' ? accent : '#96A2B5',
                  }}
                >
                  Simulate Track
                </button>
              </div>
            </section>

            {labInteractionMode === 'SIMULATE_TRACKING' && (
              <div className="grid grid-cols-2 gap-1.5 rounded-xl bg-[#151A23] p-1">
                <button
                  type="button"
                  onClick={() => onSetLabTargetMode('FACE')}
                  className="cursor-pointer rounded-lg py-1.5 text-[11px] font-semibold"
                  style={{
                    backgroundColor: labTargetMode === 'FACE' ? `${accent}26` : 'transparent',
                    color: labTargetMode === 'FACE' ? accent : '#96A2B5',
                  }}
                >
                  Face Target
                </button>
                <button
                  type="button"
                  onClick={() => onSetLabTargetMode('HAND')}
                  className="cursor-pointer rounded-lg py-1.5 text-[11px] font-semibold"
                  style={{
                    backgroundColor: labTargetMode === 'HAND' ? `${accent}26` : 'transparent',
                    color: labTargetMode === 'HAND' ? accent : '#96A2B5',
                  }}
                >
                  Hand Target
                </button>
              </div>
            )}

            <section>
              <h3 className="mb-1.5 font-mono text-[10px] font-semibold uppercase tracking-widest text-[#8C97AB]">
                Quick Triggers
              </h3>
              <div className="flex flex-wrap gap-1.5">
                <ActionChip label="Wake Up" accent={accent} active={false} onClick={onWakeUp} />
                <ActionChip
                  label="Sleep"
                  accent={accent}
                  active={petState === 'SLEEPING'}
                  onClick={onSleep}
                />
                <ActionChip
                  label="Lunge"
                  accent={accent}
                  active={petState === 'FLINCH'}
                  onClick={onTriggerLunge}
                  icon={<Zap className="h-3 w-3" />}
                />
                <ActionChip
                  label="Dizzy"
                  accent={accent}
                  active={petState === 'DIZZY'}
                  onClick={() => onTriggerState('DIZZY')}
                />
                <ActionChip
                  label="Peekaboo Dark"
                  accent={accent}
                  active={vision.isLensCovered}
                  onClick={() =>
                    onVisionChange({
                      ...vision,
                      isLensCovered: !vision.isLensCovered,
                      ambientBrightness: !vision.isLensCovered ? 0.03 : 0.72,
                    })
                  }
                />
                <ActionChip
                  label="Low Light"
                  accent={accent}
                  active={vision.isLowLight}
                  onClick={() =>
                    onVisionChange({
                      ...vision,
                      isLowLight: !vision.isLowLight,
                      ambientBrightness: !vision.isLowLight ? 0.11 : 0.72,
                    })
                  }
                />
                <ActionChip
                  label="Happy"
                  accent={accent}
                  active={petState === 'HAPPY'}
                  onClick={() => onTriggerState('HAPPY')}
                />
                <ActionChip
                  label="Wink"
                  accent={accent}
                  active={petState === 'WINK'}
                  onClick={() => onTriggerState('WINK')}
                />
                <ActionChip
                  label="Boop"
                  accent={accent}
                  active={petState === 'BOOPED'}
                  onClick={() => onTriggerState('BOOPED')}
                />
              </div>
            </section>

            <section className="space-y-2.5 border-t border-[#1D2430] pt-3">
              <div className="flex items-center justify-between">
                <h3 className="font-mono text-[10px] font-semibold uppercase tracking-widest text-[#8C97AB]">
                  Closeness & Signal
                </h3>
                <button
                  type="button"
                  onClick={() => onVisionChange({ ...EMPTY_VISION_SIGNAL })}
                  className="flex cursor-pointer items-center gap-1 rounded px-1.5 py-0.5 text-[11px] hover:bg-[#1A212D]"
                  style={{ color: accent }}
                >
                  <RotateCcw className="h-3 w-3" />
                  <span>Reset</span>
                </button>
              </div>

              <SliderRow
                label="Face Closeness"
                value={vision.faceScale}
                min={0}
                max={1}
                step={0.05}
                onChange={(faceScale) =>
                  onVisionChange({ ...vision, faceDetected: faceScale > 0.05, faceScale })
                }
              />
              <SliderRow
                label="Hand Closeness"
                value={vision.handScale}
                min={0}
                max={1}
                step={0.05}
                onChange={(handScale) =>
                  onVisionChange({ ...vision, handDetected: handScale > 0.05, handScale })
                }
              />
              <SliderRow
                label="Ambient Light"
                value={vision.ambientBrightness}
                min={0}
                max={1}
                step={0.02}
                onChange={(ambientBrightness) =>
                  onVisionChange({
                    ...vision,
                    ambientBrightness,
                    isLowLight: ambientBrightness < 0.18,
                  })
                }
              />
            </section>

            {/* Live Telemetry Block */}
            <div className="rounded-xl border border-[#1F2734] bg-[#0A0E14] p-2.5 font-mono text-[10px]">
              <p className="mb-1 text-[9px] font-bold tracking-wider" style={{ color: accent }}>
                LIVE TELEMETRY
              </p>
              <TelemetryRow label="State" value={petState} />
              <TelemetryRow label="Camera" value="WEB SIMULATOR" />
              <TelemetryRow label="Brightness" value={vision.ambientBrightness.toFixed(2)} />
              <TelemetryRow
                label="Face"
                value={
                  vision.faceDetected
                    ? `(${vision.faceX.toFixed(2)}, ${vision.faceY.toFixed(2)})`
                    : 'none'
                }
              />
              <TelemetryRow
                label="Hand"
                value={
                  vision.handDetected
                    ? `(${vision.handX.toFixed(2)}, ${vision.handY.toFixed(2)}) s=${vision.handScale.toFixed(2)}`
                    : 'none'
                }
              />
              <TelemetryRow label="Delegate" value="CANVAS 60FPS" />
            </div>
          </>
        )}
      </div>
    </div>
  );
}

function ActionChip({
  label,
  accent,
  active,
  onClick,
  icon,
}: {
  label: string;
  accent: string;
  active: boolean;
  onClick: () => void;
  icon?: React.ReactNode;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="flex cursor-pointer items-center gap-1 rounded-full px-2.5 py-1.5 text-[11px] font-medium transition-colors"
      style={{
        backgroundColor: active ? accent : '#1A202B',
        color: active ? '#000000' : '#D6DCE6',
      }}
    >
      {icon}
      <span>{label}</span>
    </button>
  );
}

function TelemetryRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-center justify-between py-0.5">
      <span className="text-[#7B879B]">{label}</span>
      <span className="text-[#DDE5F2]">{value}</span>
    </div>
  );
}

function ToggleRow({
  label,
  checked,
  accent,
  icon,
  onToggle,
}: {
  label: string;
  checked: boolean;
  accent: string;
  icon?: React.ReactNode;
  onToggle: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onToggle}
      className="flex w-full cursor-pointer items-center justify-between rounded-lg py-0.5 text-left"
    >
      <span className="flex items-center gap-1.5 text-xs text-[#C6D0DF]">
        {icon && <span className="opacity-75">{icon}</span>}
        <span>{label}</span>
      </span>
      <span
        className="relative inline-flex h-5 w-9 shrink-0 items-center rounded-full transition-colors"
        style={{ backgroundColor: checked ? accent : '#232A36' }}
      >
        <span
          className={`inline-block h-3.5 w-3.5 rounded-full transition-transform ${
            checked ? 'translate-x-4.5 bg-black' : 'translate-x-1 bg-[#9AA6BA]'
          }`}
        />
      </span>
    </button>
  );
}

function SliderRow({
  label,
  value,
  min,
  max,
  step,
  onChange,
}: {
  label: string;
  value: number;
  min: number;
  max: number;
  step: number;
  onChange: (value: number) => void;
}) {
  return (
    <div>
      <div className="mb-1 flex items-center justify-between">
        <span className="text-[11px] text-[#9AA4B4]">{label}</span>
        <span className="font-mono text-[10px] text-[#DCE4F0]">{value.toFixed(2)}</span>
      </div>
      <input
        type="range"
        min={min}
        max={max}
        step={step}
        value={value}
        onChange={(e) => onChange(Number(e.target.value))}
        className="aura-slider w-full"
      />
    </div>
  );
}
