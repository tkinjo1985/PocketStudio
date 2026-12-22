set -eu
base=$1
pkg=$2
mkdir classes
javac -proc:none --release 8 -Xlint:-options -encoding UTF-8 -classpath "$base/lib/android.jar" -d classes MainActivity.java
java -Xmx512m -cp "$base/lib/r8.jar" com.android.tools.r8.D8 --min-api 28 --lib "$base/lib/android.jar" --output . classes/${pkg//.//}/*.class
aapt package -f -M AndroidManifest.xml -S res -I "$base/lib/android.jar" -F raw.apk
aapt add raw.apk classes.dex
zipalign -f 4 raw.apk aligned.apk
apksigner sign --ks "$base/studio.jks" --ks-pass "file:$base/signpass" --out app.apk aligned.apk
apksigner verify app.apk
