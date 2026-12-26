# Mac - SMS: sheria za R8 (kupunguza na kuboresha app wakati wa kujenga)
# Activities, receivers na services zinalindwa kiotomatiki kupitia AndroidManifest.
-keepattributes SourceFile,LineNumberTable

# WorkManager: linda Worker ili ipatikane kwa jina wakati wa kuendesha
-keep class tz.mac.sms.RelayWorker { *; }
