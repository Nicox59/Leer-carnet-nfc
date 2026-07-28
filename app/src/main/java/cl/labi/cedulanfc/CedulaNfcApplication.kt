package cl.labi.cedulanfc

import android.app.Application
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

class CedulaNfcApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        val installed = Security.getProvider(BouncyCastleProvider.PROVIDER_NAME)
        if (installed?.javaClass != BouncyCastleProvider::class.java) {
            Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
            Security.insertProviderAt(BouncyCastleProvider(), 1)
        }
    }
}
