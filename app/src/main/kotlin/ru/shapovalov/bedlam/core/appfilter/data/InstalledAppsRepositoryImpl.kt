package ru.shapovalov.bedlam.core.appfilter.data

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.appfilter.domain.model.InstalledApp
import ru.shapovalov.bedlam.core.appfilter.domain.repository.InstalledAppsRepository

@Inject
class InstalledAppsRepositoryImpl(
    private val context: Context,
) : InstalledAppsRepository {

    override suspend fun list(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val ownPackage = context.packageName
        val packages = loadPackagesWithPermissions(pm)
        if (packages != null) {
            packages.asSequence()
                .mapNotNull { pkg ->
                    val appInfo = pkg.applicationInfo ?: return@mapNotNull null
                    if (pkg.packageName == ownPackage) return@mapNotNull null
                    if (pkg.requestedPermissions?.contains(Manifest.permission.INTERNET) != true) {
                        return@mapNotNull null
                    }
                    InstalledApp(
                        packageName = pkg.packageName,
                        label = pm.getApplicationLabel(appInfo).toString(),
                        isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    )
                }
                .sortedWith(compareBy({ it.isSystem }, { it.label.lowercase() }))
                .toList()
        } else {
            // Fallback if GET_PERMISSIONS payload exceeds Binder transaction limit on devices with many apps.
            pm.getInstalledApplications(0)
                .asSequence()
                .mapNotNull { info ->
                    if (info.packageName == ownPackage) return@mapNotNull null
                    if (pm.checkPermission(Manifest.permission.INTERNET, info.packageName) !=
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        return@mapNotNull null
                    }
                    InstalledApp(
                        packageName = info.packageName,
                        label = pm.getApplicationLabel(info).toString(),
                        isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                    )
                }
                .sortedWith(compareBy({ it.isSystem }, { it.label.lowercase() }))
                .toList()
        }
    }

    private fun loadPackagesWithPermissions(pm: PackageManager): List<PackageInfo>? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }
    } catch (_: Exception) {
        null
    }
}
