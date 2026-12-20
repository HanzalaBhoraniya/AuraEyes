import type { PetHapticEvent } from './petModels';

export class PetHaptics {
  enabled = true;

  trigger(event: PetHapticEvent): void {
    if (!this.enabled || typeof navigator === 'undefined' || !('vibrate' in navigator)) {
      return;
    }
    try {
      switch (event) {
        case 'SOFT_TAP':
          navigator.vibrate(14);
          break;
        case 'BOOP':
          navigator.vibrate(28);
          break;
        case 'WAKE_GENTLE':
          navigator.vibrate([22, 48, 18]);
          break;
        case 'HAPPY_DOUBLE':
          navigator.vibrate([20, 44, 24]);
          break;
        case 'STARTLED_PULSE':
          navigator.vibrate([40, 30, 40]);
          break;
        case 'PURR_TICK':
          navigator.vibrate(16);
          break;
      }
    } catch {
      // Safe swallow on restricted browsers
    }
  }
}
