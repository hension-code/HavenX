package sh.haven.core.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import sh.haven.core.data.db.ConnectionDao
import sh.haven.core.data.db.entities.ConnectionProfile
import sh.haven.core.security.KeyEncryption
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for [ConnectionProfile] that transparently encrypts/decrypts the four
 * password fields (sshPassword, vncPassword, rdpPassword, smbPassword) at the
 * repository boundary.
 *
 * Callers always see plaintext passwords; the database stores Tink-encrypted
 * ciphertext (see [KeyEncryption]). Legacy plaintext values written before this
 * layer was added are returned as-is and re-encrypted on the next save.
 */
@Singleton
class ConnectionRepository @Inject constructor(
    private val connectionDao: ConnectionDao,
    @ApplicationContext private val context: Context,
) {
    // In-memory cache mapping Tink ciphertext -> decrypted plaintext so repeated
    // Room emissions (e.g. markConnected updating lastConnected) skip redundant AES-GCM work.
    private val decryptCache = ConcurrentHashMap<String, String>()

    fun observeAll(): Flow<List<ConnectionProfile>> =
        connectionDao.observeAll()
            .map { list -> list.map(::decryptProfile) }
            .flowOn(Dispatchers.Default)

    suspend fun getAll(): List<ConnectionProfile> =
        connectionDao.getAll().map(::decryptProfile)

    suspend fun getById(id: String): ConnectionProfile? =
        connectionDao.getById(id)?.let(::decryptProfile)

    /** Save a profile, encrypting password fields at rest. */
    suspend fun save(profile: ConnectionProfile) =
        connectionDao.upsert(encryptProfile(profile))

    suspend fun delete(id: String) = connectionDao.deleteById(id)

    suspend fun markConnected(id: String) = connectionDao.updateLastConnected(id)

    /** Update VNC settings, encrypting the password before it reaches the DB. */
    suspend fun saveVncSettings(id: String, port: Int, password: String?, sshForward: Boolean) =
        connectionDao.updateVncSettings(id, port, KeyEncryption.encryptString(context, password), sshForward)

    private fun encryptProfile(profile: ConnectionProfile): ConnectionProfile = profile.copy(
        sshPassword = KeyEncryption.encryptString(context, profile.sshPassword),
        vncPassword = KeyEncryption.encryptString(context, profile.vncPassword),
        rdpPassword = KeyEncryption.encryptString(context, profile.rdpPassword),
        smbPassword = KeyEncryption.encryptString(context, profile.smbPassword),
    )

    private fun decryptField(value: String?): String? {
        if (value == null) return null
        decryptCache[value]?.let { return it }
        val decrypted = KeyEncryption.decryptString(context, value) ?: return null
        if (decryptCache.size > MAX_DECRYPT_CACHE_SIZE) {
            decryptCache.clear()
        }
        decryptCache[value] = decrypted
        return decrypted
    }

    private fun decryptProfile(profile: ConnectionProfile): ConnectionProfile = profile.copy(
        sshPassword = decryptField(profile.sshPassword),
        vncPassword = decryptField(profile.vncPassword),
        rdpPassword = decryptField(profile.rdpPassword),
        smbPassword = decryptField(profile.smbPassword),
    )

    private companion object {
        const val MAX_DECRYPT_CACHE_SIZE = 512
    }
}
