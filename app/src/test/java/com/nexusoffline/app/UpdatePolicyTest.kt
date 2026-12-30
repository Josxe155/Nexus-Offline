package com.nexusoffline.app
import android.content.pm.PackageInstaller
import org.junit.Assert.*
import org.junit.Test
class UpdatePolicyTest {
    @Test fun versionProgression(){assertTrue(UpdatePolicy.newer("5.0","0.3.0"));assertTrue(UpdatePolicy.newer("5.1","5.0"));assertTrue(UpdatePolicy.newer("6.1","5.5"));assertFalse(UpdatePolicy.newer("5.0","5.0.0"));assertFalse(UpdatePolicy.newer("5.0","6.1"))}
    @Test fun specificInstallFailures(){
        assertTrue(UpdatePolicy.message(PackageInstaller.STATUS_FAILURE_CONFLICT).contains("firma"))
        assertTrue(UpdatePolicy.message(PackageInstaller.STATUS_FAILURE_STORAGE).contains("espacio"))
        assertTrue(UpdatePolicy.message(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE).contains("compatible"))
    }
}
