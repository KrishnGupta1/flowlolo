# 📱 FLOWLOLO APK — SIRF BROWSER SE (bina IDE, bina terminal, bina token)

_Yeh sabse aasan tarika hai: zip ko GitHub website pe upload karo, cloud APK banayega._

## STEP 1 — Repo banao (2 min)
1. Chrome mein kholo: **https://github.com/new**
2. Repository name: **flowlolo** (chhote letters)
3. Public rahe · kuch tick mat karo
4. **Create repository** dabao

## STEP 2 — Workflow file banao (3 min)
1. Repo page pe **"Add file"** (ya "creating a new file" link) → **"Create new file"**
   - Mobile pe "Add file" na dikhe to Chrome menu (⋮) → **Desktop site** on karo
2. File ka naam likho: **`.github/workflows/build-apk.yml`**
   - (dot se shuru, slash type karne pe folder auto ban jata hai)
3. Neeche bade box mein **build-apk-upload.yml ka content paste karo**
   (Arena workspace mein `FlowLoLo/build-apk-upload.yml` file kholke copy karo)
4. Neeche **"Commit changes"** green button dabao

## STEP 3 — ZIP upload karo (5 min)
1. Repo page pe **"Add file" → "Upload files"**
2. **"choose your files"** pe tap → Downloads se **`FlowLoLo-app-source.zip`** select karo
   (8.8 MB wala latest zip — Arena workspace se download kiya tha)
3. Neeche **"Commit changes"** dabao → upload shuru (2-5 min)

## STEP 4 — APK download (15-25 min wait)
1. Repo mein **Actions** tab kholo: **https://github.com/rkinfluventamedia/flowlolo/actions**
2. 🟡 yellow = chal raha hai · ✅ green = ho gaya
3. Green run pe tap → neeche **Artifacts** → **FlowLoLo-debug-APK** download
4. Zip kholo → **FlowLoLo_0.2.0-flowlolo-debug.apk** → tap → Install 🎉

## Problem ho to
- Red ❌ run → tap karo → failed step kholo → error lines copy → Arena chat mein paste
- "Add file" na dikhe → Chrome ⋮ → Desktop site
