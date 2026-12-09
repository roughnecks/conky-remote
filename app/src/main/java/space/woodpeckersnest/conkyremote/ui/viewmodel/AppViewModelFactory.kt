package space.woodpeckersnest.conkyremote.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepository
import space.woodpeckersnest.conkyremote.data.repository.AppLogRepositoryImpl
import space.woodpeckersnest.conkyremote.data.repository.ServerRepository
import space.woodpeckersnest.conkyremote.data.repository.ServerRepositoryImpl

class AppViewModelFactory(
    private val repository: ServerRepository,
    private val logRepository: AppLogRepository
) : ViewModelProvider.Factory {

    companion object {
        private const val TAG = "AppViewModelFactory"

        @Volatile
        private var INSTANCE: AppViewModelFactory? = null

        fun getInstance(context: Context): AppViewModelFactory {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppViewModelFactory(
                    ServerRepositoryImpl.getInstance(context.applicationContext),
                    AppLogRepositoryImpl.getInstance(context.applicationContext)
                ).also { INSTANCE = it }
            }
        }

        fun createForTest(
            repository: ServerRepository,
            logRepository: AppLogRepository = AppLogRepositoryImpl.getInstanceForTest()
        ): AppViewModelFactory {
            return AppViewModelFactory(repository, logRepository)
        }
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        Log.d(TAG, "Creating ViewModel for class: ${modelClass.name}")
        return try {
            when {
                modelClass.isAssignableFrom(DashboardViewModel::class.java) -> {
                    DashboardViewModel(repository) as T
                }
                modelClass.isAssignableFrom(ProfilesViewModel::class.java) -> {
                    ProfilesViewModel(repository) as T
                }
                modelClass.isAssignableFrom(CpuGraphViewModel::class.java) -> {
                    CpuGraphViewModel(repository, logRepository) as T
                }
                modelClass.isAssignableFrom(LogsViewModel::class.java) -> {
                    LogsViewModel(logRepository) as T
                }
                else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create ViewModel instance for ${modelClass.name}", e)
            throw e
        }
    }
}
