# R8 / ProGuard rules for Mantissa.
# History and editor state use hand-written JSON codecs (MathNode / HistoryJson) with no
# reflection, and Mantissa is 100% offline with no network or third-party serialization SDKs.

# Keep the entry-point Activity and AndroidViewModel constructor used by ViewModelProvider.
-keep public class dev.kosuke.mantissa.MainActivity
-keepclassmembers class dev.kosuke.mantissa.MantissaViewModel {
    public <init>(android.app.Application);
}
