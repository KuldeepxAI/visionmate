import { nativeBridge } from "./nativeBridge";

export const analyzeImage = async (
  base64Image: string,
  onProgress?: (progress: string) => void
): Promise<string> => {
  try {
    if (onProgress) {
      onProgress("Analyzing image on-device...");
    }
    const description = await nativeBridge.vision.analyze(base64Image);
    return description;
  } catch (error) {
    console.error("Error analyzing image natively:", error);
    throw new Error("Failed to analyze image using on-device model.");
  }
};
