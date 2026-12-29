# Gson czyta te klasy przez refleksje; nazwy pol sa w plikach na telefonie.
-keep class pl.licznik.app.Jazda { *; }
-keep class pl.licznik.app.TrasaPoz { *; }
-keep class pl.licznik.app.Czesc { *; }
-keep class pl.licznik.core.StravaTokens { *; }
-keepattributes Signature
-keep class * extends com.google.gson.reflect.TypeToken
