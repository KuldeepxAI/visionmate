import React, { useState, useEffect } from "react";
import Camera from "@/components/Camera";
import AnalysisResult from "@/components/AnalysisResult";
import { analyzeImage } from "@/services/imageAnalysisService";
import { voiceCommandService } from "@/services/voiceCommandService";
import { ttsService } from "@/services/ttsService";
import { useToast } from "@/components/ui/use-toast";
import { Mic, MicOff } from "lucide-react";
import { cn } from "@/lib/utils";

const Index = () => {
  const [capturedImage, setCapturedImage] = useState<string | null>(null);
  const [analysisResult, setAnalysisResult] = useState<string>("");
  const [isProcessing, setIsProcessing] = useState(false);
  const [voiceCommandsActive, setVoiceCommandsActive] = useState(false);
  const { toast } = useToast();

  useEffect(() => {
    // Provide initial audio instruction
    speakWelcomeMessage();

    return () => {
      voiceCommandService.stopListening();
    };
  }, []);

  const toggleVoiceCommands = () => {
    if (voiceCommandsActive) {
      voiceCommandService.stopListening();
      setVoiceCommandsActive(false);
      toast({
        title: "Voice Commands Disabled",
        description: "Voice commands have been turned off."
      });
      ttsService.speak("Voice commands disabled.");
    } else {
      voiceCommandService.startListening((command) => {
        if (command === "capture") handleCaptureFromVoice();
        else if (command === "stop" || command === "back") handleBack();
      });
      setVoiceCommandsActive(true);
      toast({
        title: "Voice Commands Enabled",
        description: "You can now use voice commands."
      });
      ttsService.speak("Voice commands enabled.");
    }
  };

  const handleCaptureFromVoice = () => {
    // To implement voice capture, we need a ref to the camera to trigger capture
    // For now, we'll just announce it's not fully wired
    ttsService.speak("Voice capture initiated, please tap screen.");
  };

  const handleCapture = async (imageData?: string) => {
    if (isProcessing) return;
    
    if (imageData) {
      setCapturedImage(imageData);
      setIsProcessing(true);
      
      try {
        const result = await analyzeImage(imageData);
        setAnalysisResult(result);
      } catch (error) {
        console.error("Error analyzing image:", error);
        toast({
          title: "Analysis Error",
          description: "There was an error analyzing the image.",
          variant: "destructive"
        });
        ttsService.speak("There was an error analyzing the image.");
      } finally {
        setIsProcessing(false);
      }
    }
  };

  const handleBack = () => {
    setCapturedImage(null);
    setAnalysisResult("");
  };

  const handleRecapture = () => {
    setCapturedImage(null);
    setAnalysisResult("");
    ttsService.speak("Ready to capture a new image.");
  };

  const speakWelcomeMessage = () => {
    ttsService.speak("Welcome to VisionMate. Tap anywhere to capture.");
  };

  return (
    <div className="min-h-screen bg-background text-foreground flex flex-col">
      <header className="flex items-center justify-center p-4 bg-secondary">
        <h1 className="text-2xl font-bold">VisionMate</h1>
      </header>
      
      <main className="flex-1 relative">
        {capturedImage && analysisResult ? (
          <AnalysisResult 
            imageUrl={capturedImage}
            description={analysisResult}
            onBack={handleBack}
            onRecapture={handleRecapture}
          />
        ) : (
          <Camera 
            onImageCapture={handleCapture}
            isProcessing={isProcessing}
          />
        )}
      </main>
      
      <footer className="p-4 flex justify-center">
        <button
          onClick={toggleVoiceCommands}
          className={cn(
            "flex items-center justify-center p-3 rounded-full touch-target transition-colors",
            voiceCommandsActive ? "bg-primary text-primary-foreground" : "bg-secondary text-secondary-foreground"
          )}
          aria-label={voiceCommandsActive ? "Disable voice commands" : "Enable voice commands"}
        >
          {voiceCommandsActive ? <Mic className="h-6 w-6" /> : <MicOff className="h-6 w-6" />}
        </button>
      </footer>
    </div>
  );
};

export default Index;
