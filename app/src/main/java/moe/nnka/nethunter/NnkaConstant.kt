package moe.nnka.nethunter

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File

class NnkaConstant {

    companion object {

        const val PACKAGE_NAME = "moe.nnka.nethunter"
        const val PACKAGE_PATH = "/data/data/$PACKAGE_NAME"

        const val KALI_PATH = "$PACKAGE_PATH/kali-arm64"

        fun isKaliExist(): Boolean {
            return File(KALI_PATH).exists()
        }

        fun getPackageAppPath(context: Context): String {
            return File(context.applicationInfo.nativeLibraryDir).toString()
        }

        fun getAppVersion(context: Context): String {
            return try {
                val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(0)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0)
                }
                packageInfo.versionName ?: "unknown"
            } catch (e: Exception) {
                "unknown"
            }
        }
    }
}