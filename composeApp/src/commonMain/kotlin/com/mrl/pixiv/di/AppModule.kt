package com.mrl.pixiv.di

import com.mrl.pixiv.artwork.di.ArtworkModule
import com.mrl.pixiv.collection.di.CollectionModule
import com.mrl.pixiv.comment.di.CommentModule
import com.mrl.pixiv.common.ai.di.AiModule
import com.mrl.pixiv.common.datasource.local.di.LocalDataSourceModule
import com.mrl.pixiv.common.di.CoreModule
import com.mrl.pixiv.common.network.di.NetworkModule
import com.mrl.pixiv.common.repository.di.RepositoryModule
import com.mrl.pixiv.community.di.CommunityModule
import com.mrl.pixiv.follow.di.FollowModule
import com.mrl.pixiv.history.di.HistoryModule
import com.mrl.pixiv.login.di.LoginModule
import com.mrl.pixiv.main.di.MainFeatureModule
import com.mrl.pixiv.manga.di.MangaModule
import com.mrl.pixiv.novel.di.NovelModule
import com.mrl.pixiv.picture.di.PictureModule
import com.mrl.pixiv.report.di.ReportModule
import com.mrl.pixiv.setting.di.SettingModule
import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.Module

// 各库在自己的编译目标内注册绑定，应用只扫描自己负责的启动组件。
@Module(
    includes = [
        AiModule::class,
        CoreModule::class,
        LocalDataSourceModule::class,
        NetworkModule::class,
        RepositoryModule::class,
        ArtworkModule::class,
        CollectionModule::class,
        CommentModule::class,
        CommunityModule::class,
        FollowModule::class,
        HistoryModule::class,
        LoginModule::class,
        MainFeatureModule::class,
        MangaModule::class,
        NovelModule::class,
        PictureModule::class,
        ReportModule::class,
        SettingModule::class,
    ],
)
@ComponentScan("com.mrl.pixiv.splash")
object AppModule
