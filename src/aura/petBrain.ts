import {
  DEFAULT_TARGET_POSE,
  EMPTY_VISION_SIGNAL,
  type EyeTargetPose,
  type PetHapticEvent,
  type PetSoundEvent,
  type PetState,
  type VisionSignal,
} from './petModels';

export interface BrainSnapshot {
  state: PetState;
  hasAwakened: boolean;
  targetPose: EyeTargetPose;
}

const clamp = (v: number, min: number, max: number) => Math.max(min, Math.min(max, v));

const poseWith = (overrides: Partial<EyeTargetPose>): EyeTargetPose => ({
  ...DEFAULT_TARGET_POSE,
  ...overrides,
});

export class PetBrain {
  private hasAwakened = false;
  private state: PetState = 'SLEEPING';
  private manualOverrideState: PetState | null = null;
  private manualOverrideTimer = 0;

  private stateTimer = 0;
  private autoStateDuration = 0;
  private pendingFollowUpState: PetState | null = null;
  private pendingFollowUpDuration = 0;

  private inactivityTimer = 0;
  private totalTime = 0;

  private flinchCooldown = 0;
  private dizzyCooldown = 0;
  private foundYouCooldown = 0;
  private wasTrackingFace = false;

  private nextBlinkIn = 2.8;
  private blinkTimer = 0;
  private pendingDoubleBlink = false;

  private nextSaccadeIn = 2.2;
  private idleGazeX = 0;
  private idleGazeY = 0;
  private nextMicroSaccadeIn = 1.4;
  private microSaccadeX = 0;
  private microSaccadeY = 0;

  private isTouchActive = false;
  private touchX = 0;
  private touchY = 0;
  private lastTouchX = 0;
  private rubEnergy = 0;
  private touchHoldTimer = 0;
  private holdPurrCooldown = 0;

  private vision: VisionSignal = { ...EMPTY_VISION_SIGNAL };
  private idleSleepTimeoutSec = 60;
  private flinchSensitivity = 0.6;

  private readonly onSound: (event: PetSoundEvent) => void;
  private readonly onHaptic: (event: PetHapticEvent) => void;

  constructor(
    onSound: (event: PetSoundEvent) => void = () => {},
    onHaptic: (event: PetHapticEvent) => void = () => {}
  ) {
    this.onSound = onSound;
    this.onHaptic = onHaptic;
  }

  updateSettings(idleSleepTimeoutSec: number, flinchSensitivity = this.flinchSensitivity): void {
    this.idleSleepTimeoutSec = Math.max(0, idleSleepTimeoutSec);
    this.flinchSensitivity = clamp(flinchSensitivity, 0.2, 1);
  }

  onVisionSignal(signal: VisionSignal): void {
    const prevCovered = this.vision.isLensCovered;
    const prevFace = this.vision.faceDetected;
    this.vision = { ...signal };

    if (!this.hasAwakened) {
      this.wasTrackingFace = signal.faceDetected;
      return;
    }

    if (signal.isLensCovered && !prevCovered) {
      this.manualOverrideState = null;
      this.pendingFollowUpState = null;
      this.setState('PEEKABOO_DARK', 0);
      this.onSound('PEEKABOO');
      this.onHaptic('SOFT_TAP');
      return;
    }
    if (
      !signal.isLensCovered &&
      prevCovered &&
      (this.state === 'PEEKABOO_DARK' || this.state === 'COVERED')
    ) {
      this.manualOverrideState = null;
      this.setState('PEEKABOO_REVEAL', 1.35);
      this.onSound('HAPPY_GIGGLE');
      this.onHaptic('HAPPY_DOUBLE');
      return;
    }

    if (signal.dizzyWaveDetected && this.dizzyCooldown <= 0 && !signal.isLensCovered) {
      this.manualOverrideState = null;
      this.pendingFollowUpState = null;
      this.dizzyCooldown = 4.0;
      this.setState('DIZZY', 2.2);
      this.onSound('DIZZY_WOBBLE');
      this.onHaptic('STARTLED_PULSE');
      return;
    }

    const lungeThreshold = 1.15 - this.flinchSensitivity * 0.72;
    const rushDetected = signal.handDetected && signal.handGrowthRate > lungeThreshold;
    if (rushDetected && this.flinchCooldown <= 0 && !signal.isLensCovered && this.state !== 'FLINCH') {
      this.manualOverrideState = null;
      this.flinchCooldown = 1.8;
      this.pendingFollowUpState = 'PEEKING';
      this.pendingFollowUpDuration = 1.05;
      this.setState('FLINCH', 0.78);
      this.onSound('STARTLED_GASP');
      this.onHaptic('STARTLED_PULSE');
      return;
    }

    if (
      signal.faceDetected &&
      !prevFace &&
      !this.wasTrackingFace &&
      this.foundYouCooldown <= 0 &&
      (this.state === 'IDLE' ||
        this.state === 'SLEEPY' ||
        this.state === 'LOW_LIGHT_SLEEPY' ||
        this.state === 'SLEEPING')
    ) {
      this.foundYouCooldown = 5.0;
      this.blinkTimer = 0.12;
      this.onSound('FOUND_YOU');
      this.onHaptic('SOFT_TAP');
    }
    this.wasTrackingFace = signal.faceDetected;
  }

  triggerLungeReflex(): void {
    if (!this.hasAwakened) this.hasAwakened = true;
    this.inactivityTimer = 0;
    this.manualOverrideState = null;
    this.flinchCooldown = 1.8;
    this.pendingFollowUpState = 'PEEKING';
    this.pendingFollowUpDuration = 1.05;
    this.setState('FLINCH', 0.78);
    this.onSound('STARTLED_GASP');
    this.onHaptic('STARTLED_PULSE');
  }

  wakeUp(): void {
    if (
      this.hasAwakened &&
      this.state !== 'SLEEPING' &&
      this.state !== 'SLEEPY' &&
      this.state !== 'LOW_LIGHT_SLEEPY'
    ) {
      return;
    }
    this.hasAwakened = true;
    this.inactivityTimer = 0;
    this.manualOverrideState = null;
    this.pendingFollowUpState = null;
    this.setState('WAKING', 1.05);
    this.onSound('WAKE_CHIRP');
    this.onHaptic('WAKE_GENTLE');
  }

  putToSleep(): void {
    this.hasAwakened = true;
    this.manualOverrideState = 'SLEEPING';
    this.manualOverrideTimer = 0;
    this.pendingFollowUpState = null;
    this.inactivityTimer = 0;
    this.setState('SLEEPING', 0);
    this.onSound('SLEEPY_YAWN');
  }

  triggerManualState(target: PetState, durationSeconds = 2.8): void {
    if (!this.hasAwakened && target !== 'SLEEPING') {
      this.hasAwakened = true;
    }
    this.inactivityTimer = 0;
    this.pendingFollowUpState = null;
    this.manualOverrideState = target;
    const persistent =
      target === 'SLEEPING' ||
      target === 'IDLE' ||
      target === 'COVERED' ||
      target === 'PEEKABOO_DARK' ||
      target === 'LOW_LIGHT_SLEEPY';
    this.manualOverrideTimer = persistent ? 0 : durationSeconds;
    this.state = target;
    this.stateTimer = 0;

    switch (target) {
      case 'HAPPY':
      case 'PEEKABOO_REVEAL':
        this.onSound('HAPPY_GIGGLE');
        this.onHaptic('HAPPY_DOUBLE');
        break;
      case 'BOOPED':
        this.onSound('BOOP_SQUEAK');
        this.onHaptic('BOOP');
        break;
      case 'STARTLED':
      case 'FLINCH':
        if (target === 'FLINCH') {
          this.pendingFollowUpState = 'PEEKING';
          this.pendingFollowUpDuration = 1.05;
        }
        this.onSound('STARTLED_GASP');
        this.onHaptic('STARTLED_PULSE');
        break;
      case 'CURIOUS':
      case 'FACE_TRACK':
      case 'HAND_TRACK':
      case 'PEEKING':
        this.onSound('CURIOUS_PING');
        this.onHaptic('SOFT_TAP');
        break;
      case 'SLEEPY':
      case 'LOW_LIGHT_SLEEPY':
      case 'SLEEPING':
        this.onSound('SLEEPY_YAWN');
        break;
      case 'DIZZY':
        this.onSound('DIZZY_WOBBLE');
        this.onHaptic('STARTLED_PULSE');
        break;
      case 'WINK':
        this.onSound('BLINK_SOFT');
        this.onHaptic('SOFT_TAP');
        break;
      case 'COVERED':
      case 'PEEKABOO_DARK':
        this.onSound('PEEKABOO');
        this.onHaptic('SOFT_TAP');
        break;
      case 'WAKING':
        this.onSound('WAKE_CHIRP');
        this.onHaptic('WAKE_GENTLE');
        break;
      case 'IDLE':
        break;
    }
  }

  onTap(normX: number, normY: number): void {
    if (!this.hasAwakened || this.state === 'SLEEPING') {
      this.wakeUp();
      return;
    }
    this.inactivityTimer = 0;
    this.manualOverrideState = null;
    this.pendingFollowUpState = null;
    this.touchX = normX;
    this.touchY = normY;

    if (Math.abs(normX) < 0.24 && Math.abs(normY) < 0.28) {
      this.setState('BOOPED', 1.15);
      this.onSound('BOOP_SQUEAK');
      this.onHaptic('BOOP');
    } else if (normX < -0.2 && Math.abs(normY) < 0.34) {
      this.setState('WINK', 1.05);
      this.onSound('BLINK_SOFT');
      this.onHaptic('SOFT_TAP');
    } else {
      this.idleGazeX = clamp(normX, -0.85, 0.85);
      this.idleGazeY = clamp(normY, -0.7, 0.7);
      this.setState('CURIOUS', 1.6);
      this.onSound('CURIOUS_PING');
      this.onHaptic('SOFT_TAP');
    }
  }

  onDoubleTap(): void {
    if (!this.hasAwakened) {
      this.wakeUp();
      return;
    }
    this.inactivityTimer = 0;
    this.manualOverrideState = null;
    this.pendingFollowUpState = null;
    this.setState('HAPPY', 2.0);
    this.onSound('HAPPY_GIGGLE');
    this.onHaptic('HAPPY_DOUBLE');
  }

  onTouchDown(normX: number, normY: number): void {
    this.isTouchActive = true;
    this.touchX = normX;
    this.touchY = normY;
    this.lastTouchX = normX;
    this.touchHoldTimer = 0;
    this.inactivityTimer = 0;
  }

  onTouchMove(normX: number, normY: number): void {
    if (!this.hasAwakened || this.state === 'SLEEPING') return;
    const dx = Math.abs(normX - this.lastTouchX);
    this.lastTouchX = normX;
    this.touchX = normX;
    this.touchY = normY;
    this.inactivityTimer = 0;

    this.rubEnergy = Math.min(3.5, this.rubEnergy + dx * 3.1);
    if (this.rubEnergy > 2.4 && this.state !== 'DIZZY' && this.dizzyCooldown <= 0) {
      this.manualOverrideState = null;
      this.pendingFollowUpState = null;
      this.dizzyCooldown = 2.5;
      this.setState('DIZZY', 2.1);
      this.onSound('DIZZY_WOBBLE');
      this.onHaptic('STARTLED_PULSE');
      this.rubEnergy = 0;
    } else if (this.rubEnergy > 1.0 && this.state !== 'HAPPY' && this.state !== 'DIZZY') {
      this.manualOverrideState = null;
      this.setState('HAPPY', 1.45);
      this.onSound('HAPPY_GIGGLE');
      this.onHaptic('HAPPY_DOUBLE');
    }
  }

  onTouchUp(): void {
    this.isTouchActive = false;
    this.touchHoldTimer = 0;
  }

  step(rawDt: number): BrainSnapshot {
    const dt = clamp(rawDt, 0.001, 0.05);
    this.totalTime += dt;
    this.stateTimer += dt;
    this.rubEnergy = Math.max(0, this.rubEnergy - dt * 1.4);
    this.flinchCooldown = Math.max(0, this.flinchCooldown - dt);
    this.dizzyCooldown = Math.max(0, this.dizzyCooldown - dt);
    this.foundYouCooldown = Math.max(0, this.foundYouCooldown - dt);

    if (this.isTouchActive && this.hasAwakened && this.state !== 'SLEEPING') {
      this.touchHoldTimer += dt;
      this.holdPurrCooldown = Math.max(0, this.holdPurrCooldown - dt);
      if (this.touchHoldTimer > 0.7 && this.holdPurrCooldown <= 0) {
        this.holdPurrCooldown = 1.25;
        this.onSound('PURR_SOFT');
        this.onHaptic('PURR_TICK');
      }
    }

    if (this.manualOverrideState !== null && this.manualOverrideTimer > 0) {
      this.manualOverrideTimer -= dt;
      if (this.manualOverrideTimer <= 0) {
        this.manualOverrideState = null;
        if (this.pendingFollowUpState !== null) {
          const next = this.pendingFollowUpState;
          const dur = this.pendingFollowUpDuration;
          this.pendingFollowUpState = null;
          this.setState(next, dur);
        } else {
          this.setState('IDLE', 0);
        }
      }
    } else if (this.manualOverrideState === null) {
      this.arbitrateAutomaticState(dt);
    }

    if (
      this.state === 'IDLE' ||
      this.state === 'CURIOUS' ||
      this.state === 'FACE_TRACK' ||
      this.state === 'HAND_TRACK' ||
      this.state === 'SLEEPY' ||
      this.state === 'LOW_LIGHT_SLEEPY'
    ) {
      if (this.blinkTimer > 0) {
        this.blinkTimer = Math.max(0, this.blinkTimer - dt);
        if (this.blinkTimer === 0 && this.pendingDoubleBlink) {
          this.pendingDoubleBlink = false;
          this.blinkTimer = 0.14;
        }
      } else {
        this.nextBlinkIn -= dt;
        if (this.nextBlinkIn <= 0) {
          this.blinkTimer = 0.135;
          this.pendingDoubleBlink = Math.random() < 0.24;
          this.nextBlinkIn = Math.random() * 2.8 + 2.4;
        }
      }
    } else {
      this.blinkTimer = 0;
    }

    this.nextSaccadeIn -= dt;
    if (this.nextSaccadeIn <= 0) {
      this.nextSaccadeIn = Math.random() * 2.6 + 1.6;
      this.idleGazeX = (Math.random() - 0.5) * 1.1;
      this.idleGazeY = (Math.random() - 0.5) * 0.65;
    }

    this.nextMicroSaccadeIn -= dt;
    if (this.nextMicroSaccadeIn <= 0) {
      this.nextMicroSaccadeIn = Math.random() * 1.4 + 0.7;
      this.microSaccadeX = (Math.random() - 0.5) * 0.085;
      this.microSaccadeY = (Math.random() - 0.5) * 0.055;
    }

    return {
      state: this.state,
      hasAwakened: this.hasAwakened,
      targetPose: this.buildTargetPose(),
    };
  }

  private setState(next: PetState, duration: number): void {
    this.state = next;
    this.stateTimer = 0;
    this.autoStateDuration = duration;
  }

  private arbitrateAutomaticState(dt: number): void {
    if (!this.hasAwakened) {
      this.state = 'SLEEPING';
      return;
    }

    const userPresent = this.isTouchActive || this.vision.faceDetected || this.vision.handDetected;
    if (userPresent) {
      this.inactivityTimer = 0;
    } else if (this.state !== 'WAKING' && this.state !== 'SLEEPING') {
      this.inactivityTimer += dt;
    }

    if (this.vision.isLensCovered) {
      this.state = 'PEEKABOO_DARK';
      return;
    }

    if (this.autoStateDuration > 0 && this.stateTimer < this.autoStateDuration) {
      return;
    } else if (this.autoStateDuration > 0) {
      this.autoStateDuration = 0;
      if (this.pendingFollowUpState !== null) {
        const next = this.pendingFollowUpState;
        const dur = this.pendingFollowUpDuration;
        this.pendingFollowUpState = null;
        this.setState(next, dur);
        return;
      } else {
        this.setState('IDLE', 0);
      }
    }

    if (this.isTouchActive && this.state !== 'SLEEPING') {
      this.state = this.touchHoldTimer > 0.65 ? 'HAPPY' : 'CURIOUS';
      return;
    }

    if (this.vision.handDetected) {
      if (this.state === 'SLEEPING') {
        this.wakeUp();
      } else {
        this.state = 'HAND_TRACK';
      }
      return;
    }

    if (this.vision.faceDetected) {
      if (this.state === 'SLEEPING') {
        this.wakeUp();
      } else {
        this.state = 'FACE_TRACK';
      }
      return;
    }

    if (this.vision.isLowLight || this.vision.ambientBrightness < 0.18) {
      if (this.idleSleepTimeoutSec > 0 && this.inactivityTimer >= this.idleSleepTimeoutSec * 1.45) {
        this.state = 'SLEEPING';
      } else {
        this.state = 'LOW_LIGHT_SLEEPY';
      }
      return;
    }

    if (this.idleSleepTimeoutSec > 0) {
      if (this.inactivityTimer >= this.idleSleepTimeoutSec) {
        this.state = 'SLEEPING';
        return;
      }
      if (this.inactivityTimer >= this.idleSleepTimeoutSec * 0.7) {
        this.state = 'SLEEPY';
        return;
      }
    }

    this.state = 'IDLE';
  }

  private buildTargetPose(): EyeTargetPose {
    const isBlinking = this.blinkTimer > 0;
    const blinkLid = isBlinking ? 0.98 : 0;

    switch (this.state) {
      case 'SLEEPING':
        return poseWith({
          gazeX: 0,
          gazeY: 0.08,
          leftHeightScale: 0.14,
          rightHeightScale: 0.14,
          leftWidthScale: 0.94,
          rightWidthScale: 0.94,
          cornerRadiusFactor: 0.5,
          leftUpperLid: 0.42,
          rightUpperLid: 0.42,
          glowIntensity: 0.52,
          highlightVisible: 0,
          springStiffness: 95,
          springDamping: 18,
        });

      case 'WAKING': {
        const stretch = Math.sin(clamp(this.stateTimer / 1.05, 0, 1) * Math.PI);
        return poseWith({
          gazeX: 0,
          gazeY: -0.12 * stretch,
          leftHeightScale: 0.35 + stretch * 0.85,
          rightHeightScale: 0.35 + stretch * 0.85,
          leftWidthScale: 1 + stretch * 0.08,
          rightWidthScale: 1 + stretch * 0.08,
          bounceOffsetY: -0.16 * stretch,
          glowIntensity: 0.95 + 0.3 * stretch,
          highlightVisible: stretch,
          springStiffness: 190,
          springDamping: 14,
        });
      }

      case 'IDLE':
        return poseWith({
          gazeX: this.idleGazeX,
          gazeY: this.idleGazeY,
          leftUpperLid: blinkLid,
          rightUpperLid: blinkLid,
          glowIntensity: 1,
          highlightVisible: isBlinking ? 0 : 1,
        });

      case 'FACE_TRACK': {
        const gx = clamp(this.vision.faceX + this.microSaccadeX, -1, 1);
        const gy = clamp(this.vision.faceY + this.microSaccadeY, -1, 1);
        const closeness = clamp(this.vision.faceScale, 0, 1);
        return poseWith({
          gazeX: gx,
          gazeY: gy,
          convergence: closeness * 0.36,
          leftWidthScale: 1.03 + closeness * 0.05,
          rightWidthScale: 1.03 + closeness * 0.05,
          leftHeightScale: gx > 0.25 ? 1.09 : 1.02,
          rightHeightScale: gx < -0.25 ? 1.09 : 1.02,
          leftUpperLid: blinkLid,
          rightUpperLid: blinkLid,
          leftUpperLidTilt: -gx * 6,
          rightUpperLidTilt: -gx * 6,
          glowIntensity: 1.12,
          highlightVisible: isBlinking ? 0 : 1,
          springStiffness: 215,
          springDamping: 17.5,
        });
      }

      case 'HAND_TRACK': {
        const gx = clamp(this.vision.handX, -1, 1);
        const gy = clamp(this.vision.handY, -1, 1);
        const scale = clamp(this.vision.handScale, 0, 1);
        const gentleClose = scale > 0.35 && this.vision.handGrowthRate < 0.35;
        const extraWide = gentleClose ? 0.14 : 0.04;
        const gentleLean = gentleClose ? -0.055 : 0;
        return poseWith({
          gazeX: gx,
          gazeY: gy,
          convergence: clamp(scale * (gentleClose ? 0.82 : 0.52), 0, 0.9),
          leftWidthScale: 1.04 + scale * 0.08,
          rightWidthScale: 1.04 + scale * 0.08,
          leftHeightScale: 1.02 + extraWide + (gx > 0.2 ? 0.05 : 0),
          rightHeightScale: 1.02 + extraWide + (gx < -0.2 ? 0.05 : 0),
          bounceOffsetY: gentleLean,
          leftUpperLid: blinkLid,
          rightUpperLid: blinkLid,
          leftUpperLidTilt: gentleClose ? -5 : -gx * 9,
          rightUpperLidTilt: gentleClose ? 5 : -gx * 9,
          glowIntensity: gentleClose ? 1.24 : 1.15,
          highlightVisible: isBlinking ? 0 : 1,
          springStiffness: 240,
          springDamping: 16,
        });
      }

      case 'CURIOUS': {
        const gx = clamp(this.isTouchActive ? this.touchX : this.idleGazeX, -1, 1);
        const gy = clamp(this.isTouchActive ? this.touchY : this.idleGazeY, -1, 1);
        return poseWith({
          gazeX: gx,
          gazeY: gy,
          convergence: 0.16,
          leftWidthScale: 1.05,
          rightWidthScale: 1.05,
          leftHeightScale: gx > 0.2 ? 1.12 : 1.02,
          rightHeightScale: gx < -0.2 ? 1.12 : 1.02,
          leftUpperLid: blinkLid,
          rightUpperLid: blinkLid,
          leftUpperLidTilt: -gx * 9,
          rightUpperLidTilt: -gx * 9,
          glowIntensity: 1.12,
          highlightVisible: isBlinking ? 0 : 1,
          springStiffness: 220,
          springDamping: 17,
        });
      }

      case 'HAPPY': {
        const hop = Math.abs(Math.sin(this.totalTime * 7.5)) * 0.11;
        return poseWith({
          gazeX: 0,
          gazeY: -0.08,
          leftWidthScale: 1.14,
          rightWidthScale: 1.14,
          leftHeightScale: 0.88,
          rightHeightScale: 0.88,
          cornerRadiusFactor: 0.48,
          bounceOffsetY: -hop,
          glowIntensity: 1.24,
          highlightVisible: 0.65,
          contour: 'HAPPY_ARC',
          springStiffness: 220,
          springDamping: 13,
        });
      }

      case 'PEEKABOO_REVEAL': {
        const pop = Math.abs(Math.sin(this.totalTime * 10)) * 0.14;
        return poseWith({
          gazeX: 0,
          gazeY: -0.1,
          leftWidthScale: 1.18,
          rightWidthScale: 1.18,
          leftHeightScale: 1.22,
          rightHeightScale: 1.22,
          bounceOffsetY: -pop,
          glowIntensity: 1.38,
          highlightVisible: 1,
          springStiffness: 280,
          springDamping: 12,
        });
      }

      case 'BOOPED': {
        const wobble =
          Math.sin(this.totalTime * 22) * 0.04 * (1 - clamp(this.stateTimer / 1.2, 0, 1));
        return poseWith({
          gazeX: 0,
          gazeY: 0.16,
          convergence: 0.92,
          leftWidthScale: 0.94,
          rightWidthScale: 0.94,
          leftHeightScale: 1.08,
          rightHeightScale: 1.08,
          bounceOffsetY: -0.14,
          headShakeOffsetX: wobble,
          leftUpperLidTilt: 8,
          rightUpperLidTilt: -8,
          glowIntensity: 1.2,
          springStiffness: 260,
          springDamping: 12,
        });
      }

      case 'FLINCH':
      case 'STARTLED': {
        const jitter = Math.sin(this.totalTime * 38) * 0.075;
        return poseWith({
          gazeX: 0,
          gazeY: 0,
          convergence: 0.34,
          leftWidthScale: 1.14,
          rightWidthScale: 1.14,
          leftHeightScale: 0.78,
          rightHeightScale: 0.78,
          headShakeOffsetX: jitter,
          bounceOffsetY: -0.11,
          glowIntensity: 1.4,
          highlightVisible: 0,
          contour: 'STARTLED_SQUEEZE',
          springStiffness: 330,
          springDamping: 14,
        });
      }

      case 'PEEKING':
        return poseWith({
          gazeX: clamp(this.vision.handX, -0.4, 0.4) * 0.5,
          gazeY: 0.12,
          convergence: 0.18,
          leftWidthScale: 0.98,
          rightWidthScale: 1.04,
          leftHeightScale: 0.32,
          rightHeightScale: 0.88,
          leftUpperLid: 0.52,
          rightUpperLid: 0.18,
          leftUpperLidTilt: 10,
          rightUpperLidTilt: -6,
          bounceOffsetY: 0.05,
          glowIntensity: 1.08,
          highlightVisible: 0.85,
          springStiffness: 190,
          springDamping: 16,
        });

      case 'SLEEPY':
      case 'LOW_LIGHT_SLEEPY':
        return poseWith({
          gazeX: this.idleGazeX * 0.28,
          gazeY: 0.26,
          leftHeightScale: 0.74,
          rightHeightScale: 0.74,
          leftUpperLid: isBlinking ? 0.98 : 0.5,
          rightUpperLid: isBlinking ? 0.98 : 0.5,
          leftLowerLid: 0.14,
          rightLowerLid: 0.14,
          leftUpperLidTilt: 5,
          rightUpperLidTilt: -5,
          glowIntensity: this.state === 'LOW_LIGHT_SLEEPY' ? 0.68 : 0.78,
          highlightVisible: 0.48,
          springStiffness: 95,
          springDamping: 17,
        });

      case 'DIZZY':
        return poseWith({
          gazeX: Math.sin(this.totalTime * 11) * 0.72,
          gazeY: Math.sin(this.totalTime * 22) * 0.38,
          leftHeightScale: 0.72 + Math.sin(this.totalTime * 13) * 0.22,
          rightHeightScale: 0.72 - Math.sin(this.totalTime * 13) * 0.22,
          leftUpperLidTilt: 14,
          rightUpperLidTilt: -14,
          headShakeOffsetX: Math.sin(this.totalTime * 18) * 0.16,
          glowIntensity: 1.15,
          springStiffness: 240,
          springDamping: 12,
        });

      case 'WINK':
        return poseWith({
          gazeX: -0.18,
          gazeY: -0.04,
          leftWidthScale: 1.06,
          rightWidthScale: 1.04,
          leftHeightScale: 0.18,
          rightHeightScale: 1.08,
          leftUpperLid: 0.85,
          rightUpperLid: 0,
          leftUpperLidTilt: -12,
          rightUpperLidTilt: 6,
          bounceOffsetY: -0.06,
          glowIntensity: 1.18,
        });

      case 'COVERED':
      case 'PEEKABOO_DARK':
        return poseWith({
          gazeX: 0,
          gazeY: 0.28,
          convergence: 0.44,
          leftHeightScale: 0.42,
          rightHeightScale: 0.42,
          leftUpperLid: 0.64,
          rightUpperLid: 0.64,
          leftUpperLidTilt: 12,
          rightUpperLidTilt: -12,
          bounceOffsetY: 0.12,
          glowIntensity: 0.42,
          highlightVisible: 0.15,
          springStiffness: 140,
          springDamping: 18,
        });
    }
  }
}
