import { useEffect, useRef } from 'react';
import type { EyeRenderState } from '../aura/eyePhysics';
import type { EyeTheme, PetState } from '../aura/petModels';

interface EyeCanvasProps {
  renderStateRef: React.MutableRefObject<EyeRenderState>;
  petStateRef: React.MutableRefObject<PetState>;
  theme: EyeTheme;
  showGlossyHighlight: boolean;
  onFrame: (dt: number) => void;
  className?: string;
}

function hexToRgba(hex: string, alpha: number): string {
  const clean = hex.replace('#', '');
  const r = parseInt(clean.slice(0, 2), 16);
  const g = parseInt(clean.slice(2, 4), 16);
  const b = parseInt(clean.slice(4, 6), 16);
  return `rgba(${r}, ${g}, ${b}, ${Math.max(0, Math.min(1, alpha)).toFixed(4)})`;
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
): void {
  const safeR = Math.max(0, Math.min(r, w * 0.5, h * 0.5));
  ctx.beginPath();
  ctx.moveTo(x + safeR, y);
  ctx.lineTo(x + w - safeR, y);
  ctx.quadraticCurveTo(x + w, y, x + w, y + safeR);
  ctx.lineTo(x + w, y + h - safeR);
  ctx.quadraticCurveTo(x + w, y + h, x + w - safeR, y + h);
  ctx.lineTo(x + safeR, y + h);
  ctx.quadraticCurveTo(x, y + h, x, y + h - safeR);
  ctx.lineTo(x, y + safeR);
  ctx.quadraticCurveTo(x, y, x + safeR, y);
  ctx.closePath();
  ctx.fill();
}

function drawHappyArcEye(
  ctx: CanvasRenderingContext2D,
  cx: number,
  cy: number,
  width: number,
  height: number,
  glowIntensity: number,
  theme: EyeTheme
): void {
  const span = width * 0.92;
  const arcLift = height * 0.42;
  const baseY = cy + arcLift * 0.35;
  const strokeW = Math.max(12, width * 0.22);

  ctx.save();
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';

  const drawArc = () => {
    ctx.beginPath();
    ctx.moveTo(cx - span * 0.5, baseY);
    ctx.quadraticCurveTo(cx, baseY - arcLift * 1.45, cx + span * 0.5, baseY);
    ctx.stroke();
  };

  ctx.strokeStyle = hexToRgba(theme.primaryHex, Math.min(0.35, 0.18 * glowIntensity));
  ctx.lineWidth = strokeW * 2.1;
  drawArc();

  ctx.strokeStyle = hexToRgba(theme.primaryHex, Math.min(0.55, 0.34 * glowIntensity));
  ctx.lineWidth = strokeW * 1.45;
  drawArc();

  ctx.strokeStyle = theme.primaryHex;
  ctx.lineWidth = strokeW;
  drawArc();

  ctx.strokeStyle = hexToRgba(theme.highlightHex, 0.42);
  ctx.lineWidth = strokeW * 0.36;
  drawArc();

  ctx.restore();
}

function drawStartledChevronEye(
  ctx: CanvasRenderingContext2D,
  cx: number,
  cy: number,
  width: number,
  height: number,
  isLeft: boolean,
  glowIntensity: number,
  theme: EyeTheme
): void {
  const halfW = width * 0.42;
  const halfH = height * 0.36;
  const strokeW = Math.max(12, width * 0.22);

  ctx.save();
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';

  const drawChevron = () => {
    ctx.beginPath();
    if (isLeft) {
      ctx.moveTo(cx - halfW, cy - halfH);
      ctx.lineTo(cx + halfW, cy);
      ctx.lineTo(cx - halfW, cy + halfH);
    } else {
      ctx.moveTo(cx + halfW, cy - halfH);
      ctx.lineTo(cx - halfW, cy);
      ctx.lineTo(cx + halfW, cy + halfH);
    }
    ctx.stroke();
  };

  ctx.strokeStyle = hexToRgba(theme.primaryHex, Math.min(0.35, 0.18 * glowIntensity));
  ctx.lineWidth = strokeW * 2.1;
  drawChevron();

  ctx.strokeStyle = theme.primaryHex;
  ctx.lineWidth = strokeW;
  drawChevron();

  ctx.strokeStyle = hexToRgba(theme.highlightHex, 0.42);
  ctx.lineWidth = strokeW * 0.34;
  drawChevron();

  ctx.restore();
}

function drawSingleEye(
  ctx: CanvasRenderingContext2D,
  cx: number,
  cy: number,
  width: number,
  height: number,
  cornerFactor: number,
  upperLid: number,
  lowerLid: number,
  upperTiltDeg: number,
  contour: EyeRenderState['contour'],
  isLeft: boolean,
  gazeX: number,
  gazeY: number,
  glowIntensity: number,
  highlightAlpha: number,
  theme: EyeTheme
): void {
  if (contour === 'HAPPY_ARC') {
    drawHappyArcEye(ctx, cx, cy, width, height, glowIntensity, theme);
    return;
  }
  if (contour === 'STARTLED_SQUEEZE') {
    drawStartledChevronEye(ctx, cx, cy, width, height, isLeft, glowIntensity, theme);
    return;
  }

  const safeH = Math.max(8, height);
  const radius = Math.min(width, safeH) * cornerFactor;
  const left = cx - width * 0.5;
  const top = cy - safeH * 0.5;

  // Layered ambient OLED outer glow halos (zero offscreen blurs for steady 60 FPS)
  const glowLayers: Array<[number, number, number]> = [
    [1.52, 1.48, 0.055],
    [1.3, 1.28, 0.11],
    [1.13, 1.12, 0.19],
  ];

  for (const [sx, sy, alpha] of glowLayers) {
    const gw = width * sx;
    const gh = safeH * sy;
    ctx.fillStyle = hexToRgba(theme.primaryHex, Math.min(0.4, alpha * glowIntensity));
    drawRoundedRect(ctx, cx - gw * 0.5, cy - gh * 0.5, gw, gh, Math.min(gw, gh) * cornerFactor);
  }

  // Bright eye core capsule
  ctx.fillStyle = theme.primaryHex;
  drawRoundedRect(ctx, left, top, width, safeH, radius);

  // Soft center inner luminescence
  const innerW = width * 0.84;
  const innerH = safeH * 0.82;
  ctx.fillStyle = hexToRgba(theme.highlightHex, 0.24);
  drawRoundedRect(
    ctx,
    cx - innerW * 0.5,
    cy - innerH * 0.5,
    innerW,
    innerH,
    Math.min(innerW, innerH) * cornerFactor
  );

  // Glossy inner highlight dot shifting subtly with gaze
  if (highlightAlpha > 0.04 && safeH > width * 0.35) {
    const dotRadius = Math.min(width, safeH) * 0.11;
    const dotX = cx - width * 0.19 + gazeX * width * 0.08;
    const dotY = cy - safeH * 0.22 + gazeY * safeH * 0.08;
    ctx.fillStyle = `rgba(255, 255, 255, ${(0.72 * highlightAlpha).toFixed(4)})`;
    ctx.beginPath();
    ctx.arc(dotX, dotY, dotRadius, 0, Math.PI * 2);
    ctx.fill();
  }

  // Upper eyelid mask (true OLED #000000 cutout with optional tilt)
  if (upperLid > 0.01) {
    const maskH = safeH * upperLid + 10;
    const pivotY = top + maskH * 0.5;
    ctx.save();
    ctx.translate(cx, pivotY);
    ctx.rotate((upperTiltDeg * Math.PI) / 180);
    ctx.translate(-cx, -pivotY);
    ctx.fillStyle = '#000000';
    ctx.fillRect(left - width * 0.35, top - safeH * 0.4, width * 1.7, maskH + safeH * 0.4);
    ctx.restore();
  }

  // Lower eyelid mask
  if (lowerLid > 0.01) {
    const maskH = safeH * lowerLid + 10;
    ctx.fillStyle = '#000000';
    ctx.fillRect(left - width * 0.35, top + safeH - maskH, width * 1.7, maskH + safeH * 0.35);
  }
}

function drawFloatingSleepZs(
  ctx: CanvasRenderingContext2D,
  originX: number,
  originY: number,
  unit: number,
  phase: number,
  theme: EyeTheme
): void {
  ctx.save();
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  for (let idx = 0; idx < 3; idx++) {
    const progress = (phase * 0.24 + idx * 0.33) % 1;
    const x = originX + progress * unit * 0.78 + Math.sin(progress * Math.PI * 2) * unit * 0.08;
    const y = originY - progress * unit * 1.05;
    const glyphSize = unit * (0.14 + progress * 0.14);
    const alpha = Math.sin(progress * Math.PI) * 0.42;
    ctx.strokeStyle = hexToRgba(theme.primaryHex, alpha);
    ctx.lineWidth = Math.max(2, glyphSize * 0.17);
    ctx.beginPath();
    ctx.moveTo(x - glyphSize * 0.45, y - glyphSize * 0.45);
    ctx.lineTo(x + glyphSize * 0.45, y - glyphSize * 0.45);
    ctx.lineTo(x - glyphSize * 0.45, y + glyphSize * 0.45);
    ctx.lineTo(x + glyphSize * 0.45, y + glyphSize * 0.45);
    ctx.stroke();
  }
  ctx.restore();
}

function drawDizzyOrbitSparkles(
  ctx: CanvasRenderingContext2D,
  cx: number,
  cy: number,
  radiusX: number,
  radiusY: number,
  phase: number,
  theme: EyeTheme
): void {
  const count = 4;
  ctx.save();
  for (let idx = 0; idx < count; idx++) {
    const angle = phase * 3.8 + (idx * Math.PI * 2) / count;
    const x = cx + Math.cos(angle) * radiusX;
    const y = cy + Math.sin(angle) * radiusY;
    const depth = 0.55 + 0.45 * Math.sin(angle);
    const starR = radiusY * 0.42 * depth;
    const hex = idx % 2 === 0 ? theme.primaryHex : theme.highlightHex;
    const alpha = Math.min(0.95, Math.max(0.2, 0.45 + 0.5 * depth));
    ctx.fillStyle = hexToRgba(hex, alpha);
    ctx.beginPath();
    ctx.moveTo(x, y - starR);
    ctx.lineTo(x + starR * 0.28, y - starR * 0.28);
    ctx.lineTo(x + starR, y);
    ctx.lineTo(x + starR * 0.28, y + starR * 0.28);
    ctx.lineTo(x, y + starR);
    ctx.lineTo(x - starR * 0.28, y + starR * 0.28);
    ctx.lineTo(x - starR, y);
    ctx.lineTo(x - starR * 0.28, y - starR * 0.28);
    ctx.closePath();
    ctx.fill();
  }
  ctx.restore();
}

export function EyeCanvas({
  renderStateRef,
  petStateRef,
  theme,
  showGlossyHighlight,
  onFrame,
  className = '',
}: EyeCanvasProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const themeRef = useRef(theme);
  const highlightRef = useRef(showGlossyHighlight);
  const onFrameRef = useRef(onFrame);

  themeRef.current = theme;
  highlightRef.current = showGlossyHighlight;
  onFrameRef.current = onFrame;

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext('2d', { alpha: false });
    if (!ctx) return;

    let width = 0;
    let height = 0;

    const resize = () => {
      const parent = canvas.parentElement;
      const rect = parent ? parent.getBoundingClientRect() : { width: window.innerWidth, height: window.innerHeight };
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      width = Math.max(1, rect.width);
      height = Math.max(1, rect.height);
      canvas.width = Math.round(width * dpr);
      canvas.height = Math.round(height * dpr);
      canvas.style.width = `${width}px`;
      canvas.style.height = `${height}px`;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    };

    resize();
    const observer = new ResizeObserver(resize);
    if (canvas.parentElement) {
      observer.observe(canvas.parentElement);
    }

    let rafId = 0;
    let lastTime = performance.now();

    const loop = (now: number) => {
      const rawDt = (now - lastTime) / 1000;
      lastTime = now;
      const dt = Math.max(0.001, Math.min(0.05, rawDt));

      onFrameRef.current(dt);
      const pose = renderStateRef.current;
      const currentTheme = themeRef.current;
      const highlightAlpha = highlightRef.current ? pose.highlightVisible : 0;

      // True OLED black full-bleed background
      ctx.fillStyle = '#000000';
      ctx.fillRect(0, 0, width, height);

      const aspect = width / Math.max(1, height);
      const unit = Math.min(width, height);

      // Subtle ambient lower glow pulse reacting gently to breathing speed
      const lowerGlowAlpha = Math.min(
        0.11,
        (0.045 + 0.035 * pose.breathingPulse) * Math.min(1.1, pose.glowIntensity)
      );
      const grad = ctx.createRadialGradient(
        width * 0.5,
        height * 0.94,
        0,
        width * 0.5,
        height * 0.94,
        unit * 0.85
      );
      grad.addColorStop(0, hexToRgba(currentTheme.primaryHex, lowerGlowAlpha));
      grad.addColorStop(1, 'rgba(0,0,0,0)');
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, width, height);

      // Responsive sizing balanced across portrait and landscape
      const baseEyeW = aspect > 1.15 ? unit * 0.255 : unit * 0.295;
      const baseEyeH = baseEyeW * 1.16;
      const gap = baseEyeW * (aspect > 1.15 ? 0.52 : 0.42);

      const maxGazeX = aspect > 1.15 ? width * 0.145 : width * 0.125;
      const maxGazeY = aspect > 1.15 ? height * 0.12 : height * 0.085;
      const centerPull = 0.08 * baseEyeW * pose.convergence;

      const groupCenterX = width * 0.5 + pose.gazeX * maxGazeX + pose.headShakeOffsetX * baseEyeW;
      const groupCenterY =
        height * 0.5 + pose.gazeY * maxGazeY + (pose.bounceOffsetY + pose.breathingOffsetY) * baseEyeH;

      const leftCenterX = groupCenterX - (baseEyeW * 0.5 + gap * 0.5) + centerPull;
      const rightCenterX = groupCenterX + (baseEyeW * 0.5 + gap * 0.5) - centerPull;

      drawSingleEye(
        ctx,
        leftCenterX,
        groupCenterY,
        baseEyeW * pose.leftWidthScale * pose.breathingScale,
        baseEyeH * pose.leftHeightScale * pose.breathingScale,
        pose.cornerRadiusFactor,
        pose.leftUpperLid,
        pose.leftLowerLid,
        pose.leftUpperLidTilt,
        pose.contour,
        true,
        pose.gazeX,
        pose.gazeY,
        pose.glowIntensity,
        highlightAlpha,
        currentTheme
      );

      drawSingleEye(
        ctx,
        rightCenterX,
        groupCenterY,
        baseEyeW * pose.rightWidthScale * pose.breathingScale,
        baseEyeH * pose.rightHeightScale * pose.breathingScale,
        pose.cornerRadiusFactor,
        pose.rightUpperLid,
        pose.rightLowerLid,
        pose.rightUpperLidTilt,
        pose.contour,
        false,
        pose.gazeX,
        pose.gazeY,
        pose.glowIntensity,
        highlightAlpha,
        currentTheme
      );

      const currentState = petStateRef.current;
      if (currentState === 'SLEEPING') {
        drawFloatingSleepZs(
          ctx,
          rightCenterX + baseEyeW * 0.25,
          groupCenterY - baseEyeH * 0.35,
          baseEyeW,
          pose.ambientPhase,
          currentTheme
        );
      }
      if (currentState === 'DIZZY') {
        drawDizzyOrbitSparkles(
          ctx,
          groupCenterX,
          groupCenterY - baseEyeH * 0.72,
          baseEyeW * 1.1,
          baseEyeH * 0.24,
          pose.ambientPhase,
          currentTheme
        );
      }

      rafId = requestAnimationFrame(loop);
    };

    rafId = requestAnimationFrame(loop);

    return () => {
      cancelAnimationFrame(rafId);
      observer.disconnect();
    };
  }, [renderStateRef, petStateRef]);

  return <canvas ref={canvasRef} className={`block h-full w-full select-none ${className}`} />;
}
