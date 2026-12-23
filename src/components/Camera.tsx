import React, { useRef, useState, useEffect } from "react";
import { Camera as CameraIcon, Volume2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { useToast } from "@/components/ui/use-toast";

interface CameraProps {
  onImageCapture: (imageData: string) => void;
  isProcessing: boolean;
}

const Camera: React.FC<CameraProps> = ({ onImageCapture, isProcessing }) => {
  const videoRef = useRef<HTMLVideoElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [isStreamActive, setIsStreamActive] = useState(false);
  const { toast } = useToast();

  useEffect(() => {
    startCamera();
    return () => { stopCamera(); };
  }, []);

  const startCamera = async () => {
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode: "environment",
          width: { ideal: 1280 },
          height: { ideal: 720 }
        }
      });

      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        setIsStreamActive(true);
        speakMessage("Camera is ready. Tap anywhere on the screen to capture your surroundings.");
      }
    } catch (error) {
      console.error("Error accessing camera:", error);
      toast({
        title: "Camera Error",
        description: "Unable to access the camera. Please check permissions and try again.",
        variant: "destructive"
      });
    }
  };

  const stopCamera = () => {
    if (videoRef.current?.srcObject) {
      const stream = videoRef.current.srcObject as MediaStream;
      stream.getTracks().forEach(track => track.stop());
      videoRef.current.srcObject = null;
      setIsStreamActive(false);
    }
  };

  const captureImage = () => {
    if (isProcessing) {
      speakMessage("Please wait while processing the current image.");
      return;
    }

    if (!isStreamActive || !videoRef.current || !canvasRef.current) {
      speakMessage("Camera is not ready. Please wait or restart the app.");
      return;
    }

    const video = videoRef.current;
    const canvas = canvasRef.current;

    // ── Resize to max 800px wide before encoding ──────────────────────────
    // Groq rejects very large base64 images. Mobile cameras can be 3000+ px.
    const MAX_WIDTH = 800;
    const scale = Math.min(1, MAX_WIDTH / video.videoWidth);
    canvas.width = Math.round(video.videoWidth * scale);
    canvas.height = Math.round(video.videoHeight * scale);

    const context = canvas.getContext("2d");
    if (!context) return;

    context.drawImage(video, 0, 0, canvas.width, canvas.height);

    // Quality 0.7 keeps it sharp while staying well under API limits
    const imageData = canvas.toDataURL("image/jpeg", 0.7);

    speakMessage("Image captured. Analyzing your surroundings.");
    onImageCapture(imageData);
  };

  const speakMessage = (message: string) => {
    import("@/services/ttsService").then(({ ttsService }) => {
      ttsService.speak(message);
    });
  };

  return (
    <div className="relative w-full h-full flex flex-col items-center justify-center bg-gray-950">
      {!isStreamActive ? (
        <div className="flex flex-col items-center gap-4 z-10 text-white p-8 text-center">
          <CameraIcon className="w-16 h-16 text-gray-500 mb-4" />
          <h2 className="text-2xl font-bold">Camera Offline</h2>
          <p className="text-gray-400">We need camera access to analyze your surroundings.</p>
          <Button onClick={startCamera} size="lg" className="mt-4">
            Retry Camera Access
          </Button>
        </div>
      ) : null}

      <video
        ref={videoRef}
        autoPlay
        playsInline
        className={cn("w-full h-full object-cover absolute inset-0", !isStreamActive && "hidden")}
        aria-label="Camera viewfinder"
        onClick={captureImage}
      />

      <canvas ref={canvasRef} className="hidden" />

      {isStreamActive && (
        <div className="absolute bottom-8 inset-x-0 flex justify-center gap-4 z-20">
          <Button
            variant="default"
            size="lg"
            className={cn(
              "rounded-full p-4 touch-target transition-all duration-200",
              isProcessing ? "bg-muted" : "bg-primary animate-pulse"
            )}
            onClick={captureImage}
            disabled={isProcessing}
            aria-label="Capture image"
          >
            <CameraIcon className="h-8 w-8" />
            <span className="sr-only">Capture Image</span>
          </Button>
        </div>
      )}

      <div className="absolute top-4 right-4 z-20">
        <Button
          variant="outline"
          size="icon"
          className="rounded-full bg-secondary/70 backdrop-blur-sm touch-target text-white"
          onClick={() => speakMessage("VisionMate is ready. Tap anywhere on the screen to capture and analyze your surroundings.")}
          aria-label="Help"
        >
          <Volume2 className="h-6 w-6" />
        </Button>
      </div>
    </div>
  );
};

export default Camera;
