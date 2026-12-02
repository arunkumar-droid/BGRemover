# BG Remover (Android)

Offline image background remover. Model: **RMBG-1.4 (BRIA) INT8 quantized**, ~44 MB.

## Features
- **Alpha** : transparent background, PNG me save hota hai
- **White** : safed background, JPG me save hota hai
- **Black** : kala background, JPG me save hota hai
- Mode badalne par model dobara nahi chalta, turant preview badal jata hai
- Edges soft rehte hain (baal waghera achhe aate hain)

## APK kaise banayein

### Tarika 1: GitHub se (laptop/Android Studio ki zarurat nahi)
1. github.com par free account banao, naya repository banao.
2. Is poore folder ki files repository me upload karo (`.github` folder bhi, wahi APK banata hai).
3. Repository me **Actions** tab kholo, **Build APK** chalne do (5-10 minute).
4. Run khulne par neeche **Artifacts > BGRemover-APK** download karo, zip kholo, `app-debug.apk` phone me install karo.

### Tarika 2: Android Studio se
1. Android Studio me **Open** karke ye folder chuno, Gradle sync hone do.
2. **Build > Build APK(s)**. APK `app/build/outputs/apk/debug/app-debug.apk` me milegi.

## Model ke baare me
- Pehli baar photo process karte waqt app model (~44 MB) download karta hai, uske baad offline chalta hai.
- Download nahi karwana ho to `model_quantized.onnx` file `app/src/main/assets/` me daal do (APK ~44 MB bada ho jayega).
- Model URL: https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model_quantized.onnx

## License (zaroori)
RMBG-1.4 **non-commercial** license par hai. Personal use theek hai. Play Store par paise kamane wale app ke liye BRIA se commercial license chahiye, ya `Remover.kt` me model ko IS-Net / U2Net (Apache-2.0) se badal do.
