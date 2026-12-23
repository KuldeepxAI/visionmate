type CommandCallback = (command: string) => void;

class VoiceCommandService {
  private isListening = false;
  private onCommandCallback: CommandCallback | null = null;
  private currentLang: string = "en-US";

  constructor() {
    window.addEventListener("stt:result", (e: any) => {
      this.isListening = false;
      const transcript = e.detail?.transcript;
      if (transcript && this.onCommandCallback) {
        this.processCommand(transcript.toLowerCase());
      }
    });
  }

  setLanguage(lang: string) {
    this.currentLang = lang;
  }

  startListening(onCommand: CommandCallback) {
    if (this.isListening) return;
    
    this.onCommandCallback = onCommand;
    this.isListening = true;
    
    if ((window as any).NativeSTT) {
      (window as any).NativeSTT.startListening(this.currentLang);
    } else {
      console.log("Mock listening started...");
      setTimeout(() => {
        window.dispatchEvent(new CustomEvent("stt:result", { detail: { transcript: "mock capture command" } }));
      }, 3000);
    }
  }

  stopListening() {
    if (!this.isListening) return;
    if ((window as any).NativeSTT) {
      (window as any).NativeSTT.stopListening();
    }
    this.isListening = false;
  }

  private processCommand(transcript: string) {
    // Basic keyword matching
    if (transcript.includes("capture") || transcript.includes("take picture") || transcript.includes("describe")) {
      this.onCommandCallback?.("capture");
    } else if (transcript.includes("stop") || transcript.includes("cancel")) {
      this.onCommandCallback?.("stop");
    } else if (transcript.includes("history")) {
      this.onCommandCallback?.("history");
    }
  }
}

export const voiceCommandService = new VoiceCommandService();
