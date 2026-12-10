# Mac - SMS – App ya SMS ya Android

App ya kutuma na kupokea SMS za kawaida kupitia laini (SIM) ya simu yako.

## Vipengele
- **Mazungumzo yote** ya SMS pamoja na majina kutoka Contacts
- **Kutafuta** (🔍 juu): unatafuta kwa neno, namba au jina, na neno ulilotafuta linakolezwa
- **SIM mbili**: kwenye mazungumzo kuna kitufe "SIM 1 / SIM 2" karibu na kitufe cha kutuma. Ukikibonyeza unabadilisha SIM.
  SIM ya chaguo-msingi unaichagua kwenye menyu ⋮ → *SIM ya kutuma ujumbe*. Kila ujumbe unaonyesha SIM iliyotumika.
- **Hali ya giza**: menyu ⋮ → *Mandhari* → Fuata simu / Mwanga / Giza
- **Private (ujumbe wa siri)** 🔒
  - Kwenye skrini kuu, bonyeza mazungumzo kwa muda mrefu kisha chagua **Hamisha kwenye Private**.
    Mara ya kwanza utaombwa kuweka nenosiri (herufi au namba 4 au zaidi).
  - Ujumbe wa namba za Private hauonekani kwenye skrini kuu wala kwenye matokeo ya kutafuta.
  - Kufungua Private (🔒 juu) kunahitaji nenosiri.
  - Ujumbe mpya wa Private unapoingia, arifa inaandika **"New notification"** tu, bila jina, namba wala maandishi ya ujumbe.
  - Private inajifunga yenyewe baada ya dakika 2 bila kutumika, au ukirudi skrini kuu.
  - Picha za skrini (screenshots) zimezuiwa ndani ya Private.
  - Ukikosea nenosiri mara 5, unasubiri kabla ya kujaribu tena.
  - **Ukisahau nenosiri:** "Umesahau nenosiri?" itafuta ujumbe WOTE wa Private, kisha utaweka nenosiri jipya. Hakuna njia nyingine ya kuurudisha.
- **Sakinisha kwenye simu nyingine**: menyu ⋮ → *Sakinisha kwenye simu nyingine*
  - **Tuma faili la app**: inatuma app yenyewe kwa WhatsApp, Bluetooth, Drive n.k. Inafanya kazi bila kuweka chochote.
  - **Tuma link**: inaonekana baada ya kuweka link ya GitHub (angalia hapa chini).

## ⚠️ Mambo muhimu kuhusu Private
Private inaficha ujumbe **ndani ya Mac - SMS**. Ujumbe wenyewe bado umehifadhiwa kwenye hifadhi ya SMS ya simu.
Kwa hiyo mtu akisakinisha app nyingine ya SMS na kuiweka kama app ya msingi, anaweza kuuona.
Kwa ulinzi zaidi, weka pia **lock ya skrini** (PIN au alama ya kidole) kwenye simu yako.

---

## Njia 1: Link ya kudumu kupitia GitHub (inapendekezwa)
GitHub itatengeneza app kila mara na kukupa link isiyobadilika. Huhitaji Android Studio.

1. Fungua akaunti bure kwenye https://github.com
2. Tengeneza repository mpya iitwe **Mac-SMS** na uchague **Public** (ili link ifanye kazi bila kuingia).
3. Pakia faili zote za folda hii (`Mac-SMS`), ikiwemo folda `.github`.
   **USIPAKIE** zip ya ufunguo (`Mac-SMS-UFUNGUO-SIRI.zip`).
4. Kwenye repository: **Settings → Secrets and variables → Actions → New repository secret**, weka siri mbili:
   - `KEYSTORE_BASE64` → maandishi yote ya faili `mac-sms.jks.base64.txt` (yako ndani ya zip ya ufunguo)
   - `KEYSTORE_PASSWORD` → nenosiri lililoandikwa kwenye `keystore.properties` (ndani ya zip ya ufunguo), baada ya `storePassword=`
5. Nenda **Actions → Tengeneza APK → Run workflow**. Baada ya dakika 5 hadi 10, app itakuwa tayari.
6. Link yako ya kudumu ni:
   `https://github.com/JINA-LAKO/Mac-SMS/releases/latest/download/Mac-SMS.apk`
   (badilisha JINA-LAKO kuwa jina lako la GitHub)
7. Fungua `app/src/main/res/values/strings.xml`, badilisha `JINA-LAKO` kwenye `download_url`, kisha pakia tena.
   Sasa kitufe cha **Tuma link** kitaonekana ndani ya app.

Kila ukibadilisha kitu na kupakia, GitHub inatengeneza toleo jipya. Link inabaki ileile.

## Njia 2: Android Studio kwenye kompyuta
1. Pakua **Android Studio**: https://developer.android.com/studio
2. **File → Open** → chagua folda `Mac-SMS`.
3. (Hiari) Ukitaka app iwe na ufunguo uleule wa GitHub, nakili `keystore/` na `keystore.properties`
   kutoka zip ya ufunguo kwenda ndani ya folda `Mac-SMS`.
4. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.

> Tumia njia moja tu ya kusakinisha. App zilizotengenezwa kwa funguo tofauti haziwezi kusakinishwa juu ya nyingine.

## Mara ya kwanza ukifungua app
1. Kubali ruhusa (SMS, Contacts, Simu/SIM, Arifa).
2. Bonyeza **Weka** kwenye utepe wa njano ili Mac - SMS iwe app ya SMS ya msingi. Hatua hii ni lazima.

## 🔑 Zip ya ufunguo (Mac-SMS-UFUNGUO-SIRI.zip)
Ndani yake kuna ufunguo wa kusaini app. **Uhifadhi mahali salama** (kwa mfano Google Drive yako binafsi) na usimpe mtu.
Ukiupoteza, matoleo mapya hayatasakinishwa juu ya app iliyopo. Itabidi uifute app (pamoja na mipangilio ya Private) kisha usakinishe upya.

## Mpangilio wa faili
- `MainActivity.kt`: skrini kuu, menyu, mandhari, SIM
- `ConversationActivity.kt`: mazungumzo na kutuma
- `SearchActivity.kt`: kutafuta
- `LockActivity.kt`, `PrivateActivity.kt`, `Prefs.kt`: Private na nenosiri
- `SimHelper.kt`: SIM mbili
- `InstallHelper.kt`: kusakinisha kwenye simu nyingine
- `Notifier.kt`: arifa (pamoja na "New notification" ya Private)
- `res/values/strings.xml`: maandishi yote, na link ya kupakua
- `res/values/colors.xml`, `res/values-night/colors.xml`: rangi za mwanga na giza
