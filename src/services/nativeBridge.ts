export interface TierInfo {
  tier: string;
  ram_gb: number;
  free_space_gb: number;
  recommended_model: string | null;
}

export const nativeBridge = {
  detectTier: (): TierInfo => {
    if ((window as any).NativeSetup) {
      const result = (window as any).NativeSetup.detectTier();
      return JSON.parse(result);
    }
    // Mock for web testing
    return { tier: "A", ram_gb: 8, free_space_gb: 10, recommended_model: "minicpm_v_4_6_q4_k_m" };
  },

  startModelDownload: (modelId: string, wifiOnly: boolean) => {
    if ((window as any).NativeSetup) {
      (window as any).NativeSetup.startModelDownload(modelId, wifiOnly);
    } else {
      console.log(`Starting mock download for ${modelId}`);
      // Simulate progress
      let p = 0;
      const interval = setInterval(() => {
        p += 10;
        window.dispatchEvent(new CustomEvent('setup:progress', { detail: { phase: 'base', percent: p } }));
        if (p >= 100) {
          clearInterval(interval);
          window.dispatchEvent(new CustomEvent('setup:progress', { detail: { phase: 'done', percent: 100 } }));
        }
      }, 1000);
    }
  },

  installedModel: (): string | null => {
    if ((window as any).NativeSetup) {
      return (window as any).NativeSetup.installedModel();
    }
    return null;
  },

  runSmokeTest: (): Promise<string> => {
    return new Promise((resolve) => {
      const handler = (e: any) => {
        window.removeEventListener('setup:smoketest', handler);
        resolve(e.detail.result);
      };
      window.addEventListener('setup:smoketest', handler);
      
      if ((window as any).NativeSetup) {
        (window as any).NativeSetup.runSmokeTest();
      } else {
        setTimeout(() => {
          window.dispatchEvent(new CustomEvent('setup:smoketest', { detail: { result: "Success: It's a test image." } }));
        }, 2000);
      }
    });
  },
  
  analyzeImage: (base64: string): Promise<string> => {
    return new Promise((resolve) => {
      const requestId = Date.now().toString();
      const handler = (e: any) => {
        if (e.detail.requestId === requestId) {
          window.removeEventListener('vision:result', handler);
          resolve(e.detail.text);
        }
      };
      window.addEventListener('vision:result', handler);
      
      if ((window as any).NativeVision) {
        (window as any).NativeVision.analyze(base64, requestId);
      } else {
        setTimeout(() => {
          resolve("Mock description for web testing.");
        }, 1000);
      }
    });
  }
};
