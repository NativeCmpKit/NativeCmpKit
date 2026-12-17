plugins {
    id("compose.multiplatform")
    id("module.publication")
}

kotlin {
    sourceSets.commonMain.dependencies {
        api(projects.nativraPermissions.nativraPermissionsCore)
        api(projects.nativraPermissions.nativraPermissionsCamera)
        api(projects.nativraPermissions.nativraPermissionsGallery)
        api(projects.nativraPermissions.nativraPermissionsLocation)
        api(projects.nativraPermissions.nativraPermissionsBackgroundLocation)
        api(projects.nativraPermissions.nativraPermissionsBluetooth)
        api(projects.nativraPermissions.nativraPermissionsContacts)
        api(projects.nativraPermissions.nativraPermissionsCalendar)
        api(projects.nativraPermissions.nativraPermissionsNotifications)
        api(projects.nativraPermissions.nativraPermissionsWifi)
        api(projects.nativraPermissions.nativraPermissionsMicrophone)
    }
}
