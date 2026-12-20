import type { PetSoundEvent } from './petModels';

interface SweepSegment {
  startFreq: number;
  endFreq: number;
  durationSec: number;
  gain: number;
}

/**
 * Zero-asset procedural synthesizer using Web Audio API (web counterpart to AudioTrack PCM synth).
 */
export class PetAudioEngine {
  private ctx: AudioContext | null = null;
  enabled = true;

  unlock(): void {
    if (typeof window === 'undefined') return;
    if (!this.ctx) {
      const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (AudioCtx) {
        this.ctx = new AudioCtx();
      }
    }
    if (this.ctx && this.ctx.state === 'suspended') {
      this.ctx.resume().catch(() => {});
    }
  }

  play(event: PetSoundEvent): void {
    if (!this.enabled || !this.ctx || this.ctx.state !== 'running') return;
    switch (event) {
      case 'WAKE_CHIRP':
        this.playSweeps([
          { startFreq: 380, endFreq: 690, durationSec: 0.11, gain: 0.14 },
          { startFreq: 690, endFreq: 1020, durationSec: 0.16, gain: 0.16 },
        ]);
        break;
      case 'FOUND_YOU':
        this.playSweeps([
          { startFreq: 520, endFreq: 780, durationSec: 0.065, gain: 0.11 },
          { startFreq: 0, endFreq: 0, durationSec: 0.03, gain: 0 },
          { startFreq: 780, endFreq: 980, durationSec: 0.085, gain: 0.12 },
        ]);
        break;
      case 'BOOP_SQUEAK':
        this.playSweeps([{ startFreq: 560, endFreq: 1180, durationSec: 0.095, gain: 0.15 }]);
        break;
      case 'HAPPY_GIGGLE':
        this.playSweeps([
          { startFreq: 580, endFreq: 880, durationSec: 0.07, gain: 0.12 },
          { startFreq: 0, endFreq: 0, durationSec: 0.045, gain: 0 },
          { startFreq: 700, endFreq: 1040, durationSec: 0.08, gain: 0.13 },
          { startFreq: 0, endFreq: 0, durationSec: 0.045, gain: 0 },
          { startFreq: 820, endFreq: 1280, durationSec: 0.11, gain: 0.12 },
        ]);
        break;
      case 'STARTLED_GASP':
        this.playSweeps([
          { startFreq: 980, endFreq: 410, durationSec: 0.08, gain: 0.15 },
          { startFreq: 420, endFreq: 1320, durationSec: 0.09, gain: 0.13 },
        ]);
        break;
      case 'CURIOUS_PING':
        this.playSweeps([{ startFreq: 490, endFreq: 760, durationSec: 0.11, gain: 0.10 }]);
        break;
      case 'SLEEPY_YAWN':
        this.playSweeps([
          { startFreq: 460, endFreq: 340, durationSec: 0.22, gain: 0.09 },
          { startFreq: 340, endFreq: 210, durationSec: 0.26, gain: 0.07 },
        ]);
        break;
      case 'PURR_SOFT':
        this.playPurr(0.28);
        break;
      case 'DIZZY_WOBBLE':
        this.playWobble(0.38);
        break;
      case 'PEEKABOO':
        this.playSweeps([
          { startFreq: 420, endFreq: 560, durationSec: 0.08, gain: 0.10 },
          { startFreq: 560, endFreq: 920, durationSec: 0.12, gain: 0.12 },
        ]);
        break;
      case 'BLINK_SOFT':
        this.playSweeps([{ startFreq: 620, endFreq: 520, durationSec: 0.055, gain: 0.05 }]);
        break;
    }
  }

  private playSweeps(segments: SweepSegment[]): void {
    const ctx = this.ctx;
    if (!ctx) return;
    let startAt = ctx.currentTime + 0.005;

    for (const seg of segments) {
      if (seg.gain > 0 && seg.startFreq > 0) {
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.setValueAtTime(seg.startFreq, startAt);
        osc.frequency.linearRampToValueAtTime(seg.endFreq, startAt + seg.durationSec);

        gain.gain.setValueAtTime(0.0001, startAt);
        gain.gain.linearRampToValueAtTime(seg.gain, startAt + seg.durationSec * 0.15);
        gain.gain.exponentialRampToValueAtTime(0.0001, startAt + seg.durationSec);

        osc.connect(gain);
        gain.connect(ctx.destination);
        osc.start(startAt);
        osc.stop(startAt + seg.durationSec + 0.02);
      }
      startAt += seg.durationSec;
    }
  }

  private playPurr(durationSec: number): void {
    const ctx = this.ctx;
    if (!ctx) return;
    const now = ctx.currentTime;
    const osc = ctx.createOscillator();
    const lfo = ctx.createOscillator();
    const lfoGain = ctx.createGain();
    const amp = ctx.createGain();

    osc.type = 'triangle';
    osc.frequency.setValueAtTime(145, now);

    lfo.frequency.setValueAtTime(24, now);
    lfoGain.gain.setValueAtTime(0.04, now);

    amp.gain.setValueAtTime(0.001, now);
    amp.gain.linearRampToValueAtTime(0.09, now + durationSec * 0.45);
    amp.gain.exponentialRampToValueAtTime(0.001, now + durationSec);

    lfo.connect(lfoGain);
    lfoGain.connect(amp.gain);
    osc.connect(amp);
    amp.connect(ctx.destination);

    osc.start(now);
    lfo.start(now);
    osc.stop(now + durationSec + 0.02);
    lfo.stop(now + durationSec + 0.02);
  }

  private playWobble(durationSec: number): void {
    const ctx = this.ctx;
    if (!ctx) return;
    const now = ctx.currentTime;
    const osc = ctx.createOscillator();
    const lfo = ctx.createOscillator();
    const lfoGain = ctx.createGain();
    const amp = ctx.createGain();

    osc.type = 'sine';
    osc.frequency.setValueAtTime(430, now);

    lfo.frequency.setValueAtTime(9.5, now);
    lfoGain.gain.setValueAtTime(135, now);

    amp.gain.setValueAtTime(0.001, now);
    amp.gain.linearRampToValueAtTime(0.11, now + 0.04);
    amp.gain.exponentialRampToValueAtTime(0.001, now + durationSec);

    lfo.connect(lfoGain);
    lfoGain.connect(osc.frequency);
    osc.connect(amp);
    amp.connect(ctx.destination);

    osc.start(now);
    lfo.start(now);
    osc.stop(now + durationSec + 0.02);
    lfo.stop(now + durationSec + 0.02);
  }
}
