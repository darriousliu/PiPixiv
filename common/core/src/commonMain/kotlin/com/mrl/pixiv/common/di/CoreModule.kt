package com.mrl.pixiv.common.di

import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.Module

@Module
@ComponentScan("com.mrl.pixiv.common.router", "com.mrl.pixiv.common.util")
object CoreModule
