export type PetState =
  | 'SLEEPING'
  | 'WAKING'
  | 'IDLE'
  | 'CURIOUS'
  | 'FACE_TRACK'
  | 'HAND_TRACK'
  | 'HAPPY'
  | 'BOOPED'
  | 'FLINCH'
  | 'PEEKING'
  | 'STARTLED'
  | 'SLEEPY'
  | 'LOW_LIGHT_SLEEPY'
  | 'DIZZY'
  | 'WINK'
  | 'PEEKABOO_DARK'
  | 'PEEKABOO_REVEAL'
  | 'COVERED';

export type LidContour = 'NEUTRAL' | 'HAPPY_ARC' | 'STARTLED_SQUEEZE';

export type LabInteractionMode = 'PET_TOUCH' | 'SIMULATE_TRACKING';
export type LabTargetMode = 'FACE' | 'HAND';

export interface EyeTheme {
  id: string;
  displayName: string;
  primaryHex: string;
  highlightHex: string;
}

export const EYE_THEMES: EyeTheme[] = [
  { id: 'cyan', displayName: 'Cyan Glow', primaryHex: '#38E8FF', highlightHex: '#D9FBFF' },
  { id: 'mint', displayName: 'Soft Mint', primaryHex: '#4DFFB8', highlightHex: '#E0FFF3' },
  { id: 'amber', displayName: 'Warm Amber', primaryHex: '#FFB84D', highlightHex: '#FFF0D4' },
  { id: 'pink', displayName: 'Blossom Pink', primaryHex: '#FF78B7', highlightHex: '#FFE2F0' },
  { id: 'white', displayName: 'Pure White', primaryHex: '#F5F8FF', highlightHex: '#FFFFFF' },
];

/**
 * Mirror of com.auraeyes.model.VisionSignal (CameraX + MediaPipe contract).
 */
export interface VisionSignal {
  faceDetected: boolean;
  faceX: number; // -1..1
  faceY: number; // -1..1
  faceScale: number; // 0..1
  handDetected: boolean;
  handX: number; // -1..1
  handY: number; // -1..1
  handScale: number; // 0..1
  handGrowthRate: number; // positive = rushing closer, negative = pulling back
  dizzyWaveDetected: boolean;
  ambientBrightness: number; // 0..1
  isLensCovered: boolean;
  isLowLight: boolean;
}

export const EMPTY_VISION_SIGNAL: VisionSignal = {
  faceDetected: false,
  faceX: 0,
  faceY: 0,
  faceScale: 0.35,
  handDetected: false,
  handX: 0,
  handY: 0,
  handScale: 0.3,
  handGrowthRate: 0,
  dizzyWaveDetected: false,
  ambientBrightness: 1,
  isLensCovered: false,
  isLowLight: false,
};

export interface EyeTargetPose {
  gazeX: number;
  gazeY: number;
  convergence: number;
  leftWidthScale: number;
  rightWidthScale: number;
  leftHeightScale: number;
  rightHeightScale: number;
  cornerRadiusFactor: number;
  leftUpperLid: number;
  rightUpperLid: number;
  leftLowerLid: number;
  rightLowerLid: number;
  leftUpperLidTilt: number;
  rightUpperLidTilt: number;
  bounceOffsetY: number;
  headShakeOffsetX: number;
  glowIntensity: number;
  highlightVisible: number;
  contour: LidContour;
  springStiffness: number;
  springDamping: number;
}

export const DEFAULT_TARGET_POSE: EyeTargetPose = {
  gazeX: 0,
  gazeY: 0,
  convergence: 0,
  leftWidthScale: 1,
  rightWidthScale: 1,
  leftHeightScale: 1,
  rightHeightScale: 1,
  cornerRadiusFactor: 0.42,
  leftUpperLid: 0,
  rightUpperLid: 0,
  leftLowerLid: 0,
  rightLowerLid: 0,
  leftUpperLidTilt: 0,
  rightUpperLidTilt: 0,
  bounceOffsetY: 0,
  headShakeOffsetX: 0,
  glowIntensity: 1,
  highlightVisible: 1,
  contour: 'NEUTRAL',
  springStiffness: 175,
  springDamping: 16.5,
};

export interface PetSettings {
  theme: EyeTheme;
  soundEnabled: boolean;
  hapticsEnabled: boolean;
  cameraTrackingEnabled: boolean;
  idleSleepTimeoutSec: number; // 25, 60, 180, or 0 for Off
  trackingSensitivity: number;
  flinchSensitivity: number;
  sleepClockEnabled: boolean;
  batterySaverAutoThrottle: boolean;
  useGpuDelegate: boolean;
  showDebugOverlay: boolean;
  showGlossyHighlight: boolean;
  orientationMode: 'full' | 'portrait' | 'landscape';
}

export const DEFAULT_PET_SETTINGS: PetSettings = {
  theme: EYE_THEMES[0],
  soundEnabled: true,
  hapticsEnabled: true,
  cameraTrackingEnabled: true,
  idleSleepTimeoutSec: 60,
  trackingSensitivity: 0.6,
  flinchSensitivity: 0.6,
  sleepClockEnabled: true,
  batterySaverAutoThrottle: true,
  useGpuDelegate: false,
  showDebugOverlay: false,
  showGlossyHighlight: true,
  orientationMode: 'full',
};

export type PetSoundEvent =
  | 'WAKE_CHIRP'
  | 'FOUND_YOU'
  | 'BLINK_SOFT'
  | 'BOOP_SQUEAK'
  | 'HAPPY_GIGGLE'
  | 'STARTLED_GASP'
  | 'CURIOUS_PING'
  | 'SLEEPY_YAWN'
  | 'PURR_SOFT'
  | 'DIZZY_WOBBLE'
  | 'PEEKABOO';

export type PetHapticEvent =
  | 'SOFT_TAP'
  | 'BOOP'
  | 'HAPPY_DOUBLE'
  | 'STARTLED_PULSE'
  | 'WAKE_GENTLE'
  | 'PURR_TICK';
