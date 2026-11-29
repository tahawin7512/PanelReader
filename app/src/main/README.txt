Panel Reader launcher icon package

Copy the five mipmap-* folders into: app/src/main/res/

Then in app/src/main/AndroidManifest.xml, add this attribute inside the <application ...> opening tag:
    android:icon="@mipmap/ic_launcher"

Do not replace MainActivity.kt. Keep the existing application attributes.
