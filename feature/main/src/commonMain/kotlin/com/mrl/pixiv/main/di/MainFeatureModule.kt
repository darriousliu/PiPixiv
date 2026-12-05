package com.mrl.pixiv.main.di

import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.Module

@Module
@ComponentScan(
    "com.mrl.pixiv.home",
    "com.mrl.pixiv.latest",
    "com.mrl.pixiv.profile",
    "com.mrl.pixiv.ranking",
    "com.mrl.pixiv.search",
)
object MainFeatureModule
