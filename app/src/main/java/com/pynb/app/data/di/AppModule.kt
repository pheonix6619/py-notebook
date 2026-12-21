package com.pynb.app.data.di

import com.pynb.app.data.OtaUpdateRepositoryImpl
import com.pynb.app.data.PythonKernelRepositoryImpl
import com.pynb.app.data.SettingsRepositoryImpl
import com.pynb.app.data.WorkspaceRepositoryImpl
import com.pynb.app.domain.repository.OtaUpdateRepository
import com.pynb.app.domain.repository.PythonKernelRepository
import com.pynb.app.domain.repository.SettingsRepository
import com.pynb.app.domain.repository.WorkspaceRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds
    @Singleton
    abstract fun bindWorkspaceRepository(impl: WorkspaceRepositoryImpl): WorkspaceRepository

    @Binds
    @Singleton
    abstract fun bindPythonKernelRepository(impl: PythonKernelRepositoryImpl): PythonKernelRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindOtaUpdateRepository(impl: OtaUpdateRepositoryImpl): OtaUpdateRepository
}
