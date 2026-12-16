# Unity player compile stubs

The APK shell (`tools/depot-to-apk/shell/PlayerActivity.java`) is compiled against
two tiny Unity APIs, `IUnityPlayerLifecycleEvents` and
`UnityPlayerForActivityOrService`. The real classes live in Unity's Android player
module and are fetched and dexed **on the device** by the app; the APK ships no
Unity classes.

On a normal x86-64 build machine `make player` downloads the real module and the
shell compiles against its `classes.jar`. On an arm64 phone that download can be
blocked, so this directory provides compile-time-only stubs with the exact
descriptors the shell uses. They must never be shipped: `build.sh` puts
`classes.jar` on javac/d8's `-cp`/`--lib`, not in the dex.

Build them as a `classes.jar`:

```sh
JAVAC=/usr/lib/jvm/java-17-openjdk-arm64/bin/javac
JAR=/usr/lib/jvm/java-17-openjdk-arm64/bin/jar
ANDROID_JAR="$ANDROID_SDK/platforms/android-36/android.jar"
mkdir -p build/stub
$JAVAC --release 17 -cp "$ANDROID_JAR" -d build/stub com/unity3d/player/*.java
$JAR --create --file classes.jar -C build/stub .
```

Place `classes.jar` at
`<player-root>/android/Variations/il2cpp/Release/Classes/classes.jar` and pass
`AP=<player-root>/android` to `build.sh`.
