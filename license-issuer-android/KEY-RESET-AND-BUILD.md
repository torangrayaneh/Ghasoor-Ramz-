# License issuer key reset

The seller app was uninstalled, so its Android Keystore private key may have been destroyed. Do not issue licenses with the old public key.

Build and install the issuer APK first. On the seller phone, initialize the new signing key and copy/export its public key. Update `PUBLIC_KEY_B64` in the vault app `LicenseManager.kt` with that exact public key, then build the vault release APK. Test one activation request and one signed response before distributing licenses.

Never commit or export the private key. Keep the issuer installed and preserve its app data; app updates must retain the same applicationId and signing identity.
