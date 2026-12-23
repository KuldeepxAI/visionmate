
import React, { useEffect } from "react";
import { ArrowLeft, Headphones, Camera, RefreshCw } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { cn } from "@/lib/utils";

interface AnalysisResultProps {
  imageUrl: string;
  description: string;
  onBack: () => void;
  onRecapture: () => void;
}

const AnalysisResult: React.FC<AnalysisResultProps> = ({ 
  imageUrl, 
  description, 
  onBack,
  onRecapture 
}) => {
  useEffect(() => {
    // Speak the analysis result when the component mounts
    speakDescription(description);
  }, [description]);

  const speakDescription = (text: string) => {
    import("@/services/ttsService").then(({ ttsService }) => {
      ttsService.speak(text);
    });
  };


  return (
    <div className="w-full h-full flex flex-col p-4 space-y-4">
      <div className="flex items-center justify-between mb-4">
        <Button
          variant="ghost"
          size="icon"
          onClick={onBack}
          className="touch-target"
          aria-label="Go back to camera"
        >
          <ArrowLeft className="h-6 w-6" />
        </Button>
        
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            onClick={() => speakDescription(description)}
            className="flex items-center gap-2 touch-target"
            aria-label="Read analysis again"
          >
            <Headphones className="h-5 w-5" />
            <span>Listen</span>
          </Button>
          
          <Button
            variant="default"
            onClick={onRecapture}
            className="flex items-center gap-2 touch-target"
            aria-label="Capture a new image"
          >
            <Camera className="h-5 w-5" />
            <span>Recapture</span>
          </Button>
        </div>
      </div>
      
      <div className="relative aspect-video w-full overflow-hidden rounded-lg mb-4">
        <img 
          src={imageUrl} 
          alt="Captured image" 
          className="w-full h-full object-cover"
        />
      </div>
      
      <Card className={cn("bg-secondary/80 backdrop-blur overflow-y-auto max-h-[50vh]")}>
        <CardContent className="pt-6">
          <h2 className="text-xl font-bold mb-2">Analysis Result</h2>
          <p className="text-lg leading-relaxed">{description}</p>
        </CardContent>
      </Card>
    </div>
  );
};

export default AnalysisResult;
