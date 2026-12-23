import React, { useState, useEffect } from 'react';
import { nativeBridge, TierInfo } from '../services/nativeBridge';
import { useNavigate } from 'react-router-dom';

export const SetupWizard: React.FC = () => {
  const [step, setStep] = useState(1);
  const [tierInfo, setTierInfo] = useState<TierInfo | null>(null);
  const [progress, setProgress] = useState(0);
  const [phase, setPhase] = useState('');
  const [testResult, setTestResult] = useState('');
  const navigate = useNavigate();

  useEffect(() => {
    if (step === 2) {
      const info = nativeBridge.detectTier();
      setTierInfo(info);
      if (info.tier === "Refuse") {
        speak("I'm sorry, but this device does not meet the requirements for VisionMate. It needs a 64-bit processor, at least 4 gigabytes of RAM, and 3 gigabytes of free storage.");
      } else {
        speak("Tier detection complete. Your device supports the " + info.tier + " tier. Please tap the screen to begin downloading the necessary models.");
      }
    }
  }, [step]);

  useEffect(() => {
    const handleProgress = (e: any) => {
      setPhase(e.detail.phase);
      setProgress(e.detail.percent);
      if (e.detail.phase === 'done') {
        speak("Download complete. Now running a quick smoke test.");
        setStep(4);
      }
    };
    window.addEventListener('setup:progress', handleProgress);
    return () => window.removeEventListener('setup:progress', handleProgress);
  }, []);

  const speak = (text: string) => {
    if ((window as any).NativeTTS) {
      (window as any).NativeTTS.speak(text, "en-IN");
    } else {
      const u = new SpeechSynthesisUtterance(text);
      window.speechSynthesis.speak(u);
    }
  };

  const nextStep = () => {
    if (step === 1) {
      speak("Welcome to VisionMate setup. Let's get started. Detecting your device capabilities now.");
      setStep(2);
    } else if (step === 2 && tierInfo && tierInfo.tier !== "Refuse") {
      speak("Starting download. Please keep the app open.");
      setStep(3);
      if (tierInfo.recommended_model) {
        nativeBridge.startModelDownload(tierInfo.recommended_model, true);
      }
    } else if (step === 4) {
      nativeBridge.runSmokeTest().then(res => {
        setTestResult(res);
        speak("Smoke test finished with result: " + res + ". Setup is complete. Tap to enter the camera.");
        setStep(5);
      });
    } else if (step === 5) {
      navigate('/');
    }
  };

  return (
    <div 
      onClick={nextStep}
      className="min-h-screen bg-gray-900 text-white flex flex-col items-center justify-center p-8 text-center cursor-pointer select-none"
      aria-live="polite"
    >
      {step === 1 && (
        <div>
          <h1 className="text-4xl font-bold mb-4">Welcome to VisionMate</h1>
          <p className="text-xl">Tap anywhere to begin setup.</p>
        </div>
      )}
      
      {step === 2 && tierInfo && (
        <div>
          <h1 className="text-3xl font-bold mb-4">Device Check</h1>
          <p className="text-xl mb-2">Tier: {tierInfo.tier}</p>
          <p className="text-xl mb-2">RAM: {tierInfo.ram_gb.toFixed(1)} GB</p>
          <p className="text-xl mb-6">Free Space: {tierInfo.free_space_gb.toFixed(1)} GB</p>
          {tierInfo.tier !== "Refuse" ? (
            <p className="text-2xl text-green-400 animate-pulse">Tap to start download</p>
          ) : (
            <p className="text-2xl text-red-500">Device not supported.</p>
          )}
        </div>
      )}

      {step === 3 && (
        <div>
          <h1 className="text-3xl font-bold mb-4">Downloading...</h1>
          <p className="text-xl mb-4">Phase: {phase}</p>
          <div className="w-full bg-gray-700 rounded-full h-6 mb-4">
            <div className="bg-blue-600 h-6 rounded-full transition-all duration-300" style={{ width: `${progress}%` }}></div>
          </div>
          <p className="text-2xl font-bold">{progress}%</p>
        </div>
      )}

      {step === 4 && (
        <div>
          <h1 className="text-3xl font-bold mb-4">Testing Inference</h1>
          <p className="text-xl animate-pulse">Running smoke test on bundled image...</p>
        </div>
      )}

      {step === 5 && (
        <div>
          <h1 className="text-3xl font-bold mb-4 text-green-400">Setup Complete!</h1>
          <p className="text-xl mb-4">{testResult}</p>
          <p className="text-2xl animate-pulse">Tap anywhere to start VisionMate</p>
        </div>
      )}
    </div>
  );
};
