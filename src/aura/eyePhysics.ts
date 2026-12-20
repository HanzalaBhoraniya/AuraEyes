import { DEFAULT_TARGET_POSE, type EyeTargetPose, type LidContour } from './petModels';

class SpringChannel {
  value: number;
  velocity = 0;

  constructor(initial: number) {
    this.value = initial;
  }

  step(target: number, stiffness: number, damping: number, dt: number): void {
    const displacement = this.value - target;
    const acceleration = -stiffness * displacement - damping * this.velocity;
    this.velocity += acceleration * dt;
    this.value += this.velocity * dt;
  }
}

export interface EyeRenderState {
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
  breathingOffsetY: number;
  breathingScale: number;
  breathingPulse: number;
  ambientPhase: number;
  glowIntensity: number;
  highlightVisible: number;
  contour: LidContour;
}

const clamp = (v: number, min: number, max: number) => Math.max(min, Math.min(max, v));

export class EyePhysics {
  private gazeX: SpringChannel;
  private gazeY: SpringChannel;
  private convergence: SpringChannel;
  private leftW: SpringChannel;
  private rightW: SpringChannel;
  private leftH: SpringChannel;
  private rightH: SpringChannel;
  private cornerRadius: SpringChannel;
  private leftUpperLid: SpringChannel;
  private rightUpperLid: SpringChannel;
  private leftLowerLid: SpringChannel;
  private rightLowerLid: SpringChannel;
  private leftTilt: SpringChannel;
  private rightTilt: SpringChannel;
  private bounceY: SpringChannel;
  private shakeX: SpringChannel;
  private glow: SpringChannel;
  private highlight: SpringChannel;
  private elapsedSeconds = 0;

  constructor(initial: EyeTargetPose = DEFAULT_TARGET_POSE) {
    this.gazeX = new SpringChannel(initial.gazeX);
    this.gazeY = new SpringChannel(initial.gazeY);
    this.convergence = new SpringChannel(initial.convergence);
    this.leftW = new SpringChannel(initial.leftWidthScale);
    this.rightW = new SpringChannel(initial.rightWidthScale);
    this.leftH = new SpringChannel(initial.leftHeightScale);
    this.rightH = new SpringChannel(initial.rightHeightScale);
    this.cornerRadius = new SpringChannel(initial.cornerRadiusFactor);
    this.leftUpperLid = new SpringChannel(initial.leftUpperLid);
    this.rightUpperLid = new SpringChannel(initial.rightUpperLid);
    this.leftLowerLid = new SpringChannel(initial.leftLowerLid);
    this.rightLowerLid = new SpringChannel(initial.rightLowerLid);
    this.leftTilt = new SpringChannel(initial.leftUpperLidTilt);
    this.rightTilt = new SpringChannel(initial.rightUpperLidTilt);
    this.bounceY = new SpringChannel(initial.bounceOffsetY);
    this.shakeX = new SpringChannel(initial.headShakeOffsetX);
    this.glow = new SpringChannel(initial.glowIntensity);
    this.highlight = new SpringChannel(initial.highlightVisible);
  }

  update(target: EyeTargetPose, rawDt: number, isSleeping: boolean): EyeRenderState {
    const dt = clamp(rawDt, 0.001, 0.05);
    this.elapsedSeconds += dt;

    const k = target.springStiffness;
    const d = target.springDamping;
    const lidK = Math.max(220, k * 1.45);
    const lidD = Math.max(20, d * 1.15);

    this.gazeX.step(target.gazeX, k * 0.9, d * 0.92, dt);
    this.gazeY.step(target.gazeY, k * 0.9, d * 0.92, dt);
    this.convergence.step(target.convergence, k * 1.05, d * 0.95, dt);

    this.leftW.step(target.leftWidthScale, k, d, dt);
    this.rightW.step(target.rightWidthScale, k, d, dt);
    this.leftH.step(target.leftHeightScale, k, d, dt);
    this.rightH.step(target.rightHeightScale, k, d, dt);
    this.cornerRadius.step(target.cornerRadiusFactor, k * 0.85, d, dt);

    this.leftUpperLid.step(target.leftUpperLid, lidK, lidD, dt);
    this.rightUpperLid.step(target.rightUpperLid, lidK, lidD, dt);
    this.leftLowerLid.step(target.leftLowerLid, lidK, lidD, dt);
    this.rightLowerLid.step(target.rightLowerLid, lidK, lidD, dt);
    this.leftTilt.step(target.leftUpperLidTilt, k, d, dt);
    this.rightTilt.step(target.rightUpperLidTilt, k, d, dt);

    this.bounceY.step(target.bounceOffsetY, 210, 12.5, dt);
    this.shakeX.step(target.headShakeOffsetX, 280, 14, dt);
    this.glow.step(target.glowIntensity, 120, 18, dt);
    this.highlight.step(target.highlightVisible, 160, 20, dt);

    const breathSpeed = isSleeping ? 0.40 : 0.72;
    const breathWave = Math.sin(this.elapsedSeconds * breathSpeed * 2 * Math.PI);
    const breathingOffsetY = breathWave * (isSleeping ? 0.032 : 0.016);
    const breathingScale = 1 + breathWave * (isSleeping ? 0.025 : 0.012);
    const breathingPulse = 0.5 + 0.5 * breathWave;

    return {
      gazeX: clamp(this.gazeX.value, -1.2, 1.2),
      gazeY: clamp(this.gazeY.value, -1.2, 1.2),
      convergence: clamp(this.convergence.value, 0, 1.15),
      leftWidthScale: clamp(this.leftW.value, 0.45, 1.35),
      rightWidthScale: clamp(this.rightW.value, 0.45, 1.35),
      leftHeightScale: clamp(this.leftH.value, 0.08, 1.35),
      rightHeightScale: clamp(this.rightH.value, 0.08, 1.35),
      cornerRadiusFactor: clamp(this.cornerRadius.value, 0.18, 0.5),
      leftUpperLid: clamp(this.leftUpperLid.value, 0, 1.05),
      rightUpperLid: clamp(this.rightUpperLid.value, 0, 1.05),
      leftLowerLid: clamp(this.leftLowerLid.value, 0, 1.05),
      rightLowerLid: clamp(this.rightLowerLid.value, 0, 1.05),
      leftUpperLidTilt: this.leftTilt.value,
      rightUpperLidTilt: this.rightTilt.value,
      bounceOffsetY: this.bounceY.value,
      headShakeOffsetX: this.shakeX.value,
      breathingOffsetY,
      breathingScale,
      breathingPulse,
      ambientPhase: this.elapsedSeconds,
      glowIntensity: clamp(this.glow.value, 0.25, 1.45),
      highlightVisible: clamp(this.highlight.value, 0, 1),
      contour: target.contour,
    };
  }
}
