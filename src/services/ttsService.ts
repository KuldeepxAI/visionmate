export const ttsService = {
  speak: (text: string, lang: string = "en-US") => {
    if ((window as any).NativeTTS) {
      (window as any).NativeTTS.speak(text, lang);
    } else {
      const u = new SpeechSynthesisUtterance(text);
      u.lang = lang;
      window.speechSynthesis.speak(u);
    }
  },
  cancel: () => {
    if ((window as any).NativeTTS) {
      (window as any).NativeTTS.cancel();
    } else {
      window.speechSynthesis.cancel();
    }
  },
  isAvailable: (lang: string) => {
    if ((window as any).NativeTTS) {
      return (window as any).NativeTTS.isAvailable(lang);
    }
    return true;
  }
};
