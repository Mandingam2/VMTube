package com.vmtube.app.core.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import com.vmtube.app.core.model.AppColorTheme
import com.vmtube.app.core.model.SponsorBlockCategory

interface AppStrings {
    val appName: String
    val navHome: String
    val navSearch: String
    val navLibrary: String
    val navSettings: String

    val modeYouTube: String
    val modeYouTubeMusic: String
    val homeRecommendedTitle: String
    val homeRecommendedSubYouTube: String
    val homeRecommendedSubMusic: String
    val homeSignedInBanner: String
    val homeLocalBanner: String
    val homeOfflineBanner: String
    val homeLocalShelfTitle: String
    val homeBecauseYouWatched: (String) -> String
    val homeDownloadsShelfTitle: String
    val homeRecentHistoryShelfTitle: String
    val recoModeLabel: String
    val recoModeOnline: String
    val recoModeLocal: String
    val recoModeBoth: String
    val historySyncModeLabel: String
    val historySyncLocal: String
    val historySyncGoogle: String
    val historySyncBoth: String
    val historySyncPromptTitle: String
    val historySyncPromptBody: String
    val historySyncLocalDesc: String
    val historySyncGoogleDesc: String
    val historySyncBothDesc: String
    val historySyncPromptFooter: String
    val homeEmptyTitle: String
    val homeEmptyBody: String
    val retryBtn: String
    val refreshBtn: String

    val searchHint: String
    val pasteLinkBtn: String
    val clearBtn: String
    val searchBtn: String
    val recentSearchesTitle: String
    val detectedVideoChip: String
    val detectedPlaylistChip: String
    val detectedMixChip: String
    val openLinkDirectlyBtn: String
    val inspectDownloadBtn: String
    val searchEmptyTitle: String
    val searchEmptySub: String
    val noResultsTitle: String
    val searchFilterAll: String
    val searchFilterSongs: String
    val searchFilterVideos: String
    val searchFilterPlaylists: String
    val searchFillSuggestionDesc: String
    val loadingMoreLabel: String
    val badgeMusicSong: String
    val badgeMusicVideo: String

    val playlistMixBadge: String
    val playlistBadge: String
    val localPlaylistBadge: String
    val trackCountFormat: (Int) -> String
    val playAllBtn: String
    val shufflePlayBtn: String
    val selectAllBtn: String
    val deselectAllBtn: String
    val downloadSelectedBtn: (Int) -> String
    val renamePlaylistBtn: String
    val deletePlaylistBtn: String

    val libraryDownloadsTab: String
    val libraryQueueTab: String
    val libraryHistoryTab: String
    val libraryPlaylistsTab: String
    val downloadsEmptyTitle: String
    val downloadsEmptySub: String
    val badgeAudioAndVideo: String
    val badgeVideoOnly: String
    val badgeAudioOnly: String
    val playVideoBtn: String
    val playAudioBtn: String
    val downloadMissingAudio: String
    val downloadMissingVideo: String
    val deleteFilesBtn: String
    val deleteConfirmTitle: String
    val deleteConfirmBody: String
    val deleteChoiceTitle: String
    val deleteOnlyVideoOption: String
    val deleteOnlyVideoSub: String
    val deleteOnlyAudioOption: String
    val deleteOnlyAudioSub: String
    val deleteBothOption: String
    val deleteBothSub: String
    val deleteVideoBtn: String
    val deleteAudioBtn: String
    val deleteBothBtn: String
    val deletedVideoOnlyToast: String
    val deletedAudioOnlyToast: String
    val deletedDownloadToast: String

    val queueEmptyTitle: String
    val queueEmptySub: String
    val queueClearFinishedBtn: String
    val statusQueued: String
    val statusDownloading: String
    val statusProcessing: String
    val statusDone: String
    val statusError: String
    val statusCancelled: String
    val cancelBtn: String
    val retryDownloadBtn: String

    val historyLocalTab: String
    val historyGoogleTab: String
    val historyEmptyTitle: String
    val historyEmptySub: String
    val clearHistoryBtn: String
    val playlistsLocalHeader: String
    val playlistsGoogleHeader: String
    val googleLibraryEmptyHint: String
    val likedVideosTitle: String
    val watchLaterTitle: String
    val likedMusicTitle: String
    val newPlaylistBtn: String
    val playlistNameHint: String
    val createBtn: String
    val saveBtn: String
    val addToPlaylistTitle: String
    val addedToPlaylistMsg: (String) -> String

    val playerAudioMode: String
    val playerVideoMode: String
    val playerOfflineBadge: String
    val playerOnlineBadge: String
    val playerLoadingStream: String
    val playerSearchingCounterpart: String
    val playerSwitchingMode: String
    val playerNoDualOfflineHint: String
    val playerQualityBtn: String
    val playerAudioTrackBtn: String
    val playerSpeedBtn: String
    val playerQueueBtn: String
    val playerDownloadBtn: String
    val playerSponsorSkippedMsg: (String) -> String
    val playerUndoSkipBtn: String
    val playerSelectQualityTitle: String
    val playerSelectAudioTrackTitle: String
    val playerSelectSpeedTitle: String
    val playerUpNextTitle: String
    val playerLyricsBtn: String
    val lyricsLoading: String
    val lyricsUnavailable: String
    val lyricsRomajiToggle: String
    val lyricsSaveOffline: String
    val lyricsSavedOffline: String
    val lyricsDeleteOffline: String
    val lyricsDeleteConfirmTitle: String
    val lyricsDeleteConfirmBody: String
    val lyricsSyncSyllable: String
    val lyricsSyncWord: String
    val lyricsSyncLine: String
    val lyricsSyncPlain: String
    val lyricsSelectSourceTitle: String
    val lyricsSearchHint: String
    val lyricsSearchingAll: String
    val lyricsNoCandidates: String
    val lyricsChooseSourceBtn: String
    val likeBtn: String
    val dislikeBtn: String
    val likedAddedToast: String
    val likedRemovedToast: String
    val dislikedToast: String
    val signInToRateToast: String
    val playlistTabLocal: String
    val playlistTabYouTube: String
    val playlistTabYtMusic: String
    val signInToUseRemotePlaylists: String
    val noRemotePlaylistsHint: String
    val playlistAddFailedToast: String
    val playNextBtn: String
    val addToQueueBtn: String
    val addedToQueueNextToast: String
    val addedToQueueEndToast: String
    val playlistAddedToQueueToast: (Int) -> String
    val shareLinkBtn: String
    val swipeToQueueLabel: String
    val pipBtnDesc: String
    val playerLockScreenDesc: String
    val playerScreenLocked: String
    val playerUnlockScreen: String
    val playerSpeed2xBadge: String
    val playerZoomFill: String
    val playerZoomFit: String
    val playerBrightnessLabel: String
    val playerVolumeLabel: String
    val queueLockedLabel: String
    val queueUnlockedLabel: String
    val queueLockedHint: String
    val queueUnlockedHint: String
    val queueMoveUpDesc: String
    val queueMoveDownDesc: String
    val queueRemoveItemDesc: String
    val googleSessionExpiredHint: String
    val playerSubtitlesBtn: String
    val subtitlesOff: String
    val subtitlesAutoSuffix: String
    val subtitlesNoneAvailable: String

    val downloadSheetTitle: String
    val downloadSheetBatchTitle: (Int) -> String
    val downloadModeVideo: String
    val downloadModeAudio: String
    val downloadModeBoth: String
    val videoSettingsHeader: String
    val audioSettingsHeader: String
    val resolutionLabel: String
    val containerLabel: String
    val audioFormatLabel: String
    val audioBitrateLabel: String
    val losslessLabel: String
    val embedMetadataLabel: String
    val embedThumbnailLabel: String
    val embedSubsLabel: String
    val downloadLyricsLabel: String
    val audioTrackLanguageLabel: String
    val audioTrackAuto: String
    val customFileNameLabel: String
    val sponsorBlockCutDownloadLabel: String
    val downloadLocationLabel: String
    val chooseFolderBtn: String
    val dontAskLocationAgain: String
    val dontAskFormatQualityAgain: String
    val startDownloadBtn: String
    val startBothDownloadsBtn: String
    val downloadQueuedToast: String

    val settingsTitle: String
    val settingsGoogleSection: String
    val googleSignedInAs: (String) -> String
    val googleLocalModeTitle: String
    val googleLocalModeDesc: String
    val googleSignInBtn: String
    val googleSignOutBtn: String
    val googleSyncNowBtn: String
    val googleLoginTitle: String
    val googleLoginHint: String
    val googleLoginDoneBtn: String

    val settingsDownloadLocationSection: String
    val currentFolderLabel: String
    val askLocationEveryTime: String
    val askFormatQualityEveryTime: String
    val defaultDownloadPrefsTitle: String
    val defaultDownloadModeLabel: String

    val settingsAppearanceSection: String
    val languageLabel: String
    val languageFr: String
    val languageEn: String
    val themeLabel: String
    val themeSystem: String
    val themeDark: String
    val themeLight: String
    val colorThemeLabel: String
    val colorThemeHint: String
    val colorThemeName: (AppColorTheme) -> String
    val swipeNextHint: String
    val swipePreviousHint: String
    val dynamicColorLabel: String
    val adaptiveThemeLabel: String
    val adaptiveThemeDesc: String
    val animatedPlayerBgLabel: String
    val animatedPlayerBgDesc: String
    val downloadProtectionTitle: String
    val downloadProtectionMusicLabel: String
    val downloadProtectionVideoLabel: String
    val downloadModeUnprotected: String
    val downloadModeProtected: String
    val protectedAudioDescOn: String
    val protectedAudioDescOff: String
    val protectedVideoDescOn: String
    val protectedVideoDescOff: String
    val protectMusicDownloadCheck: String
    val protectVideoDownloadCheck: String
    val protectedStorageLocationLabel: String
    val defaultPublicFoldersLabel: String
    val resetDefaultFolderBtn: String
    val badgeProtected: String

    val settingsEngineSection: String
    val maxConcurrentDownloadsLabel: String
    val concurrentFragmentsLabel: String
    val concurrentFragmentsHint: String
    val previewVideoQualityLabel: String
    val previewAudioQualityLabel: String
    val qualityBest: String
    val qualityMedium: String
    val qualityLow: String
    val preloadNextLabel: String
    val preloadNextOff: String
    val preloadNextMinute: String
    val preloadNextHint: (Int, Int) -> String
    val crossfadeLabel: String
    val crossfadeOff: String
    val crossfadeSecondsValue: (Int) -> String
    val crossfadeHint: String

    val settingsSponsorBlockSection: String
    val sponsorBlockEnableLabel: String
    val sponsorBlockSkipModeLabel: String
    val sponsorBlockSkipModeAuto: String
    val sponsorBlockSkipModePrompt: String
    val sponsorBlockSkipNowBtn: (String) -> String
    val sponsorBlockDismissPromptBtn: String
    val sponsorBlockAccurateCutLabel: String
    val sponsorBlockCategoriesLabel: String

    val settingsLyricsSection: String
    val musixmatchApiKeyLabel: String
    val musixmatchApiKeyHint: String
    val musixmatchApiKeyDesc: String
    val musixmatchApiKeySaved: String

    val settingsUpdatesSection: String
    val currentVersionLabel: String
    val autoCheckUpdatesLabel: String
    val updateSourceUrlLabel: String
    val updateSourceUrlHint: String
    val updateSourceSavedToast: String
    val updateSourceDesc: String
    val checkUpdatesNowBtn: String
    val checkingUpdatesMsg: String
    val appUpToDateMsg: String
    val updateAvailableTitle: String
    val updateAvailableBanner: (String) -> String
    val updateChangelogHeader: String
    val updateNoChangelog: String
    val updateDownloadInstallBtn: String
    val updateInstallNowBtn: String
    val updateDownloadingMsg: String
    val updateVerifyingMsg: String
    val updateLaterBtn: String
    val updateIgnoreVersionBtn: String
    val updateOpenReleasePageBtn: String
    val updateInstallPermissionHint: String

    val settingsMaintenanceSection: String
    val ytdlpStatusLabel: String
    val ffmpegStatusLabel: String
    val statusReady: String
    val statusInitializing: String
    val statusUnavailable: String
    val updateYtdlpBtn: String
    val updatingYtdlpMsg: String
    val viewLogsBtn: String

    val logsTitle: String
    val logsAppTab: String
    val logsCrashTab: String
    val logsEmpty: String
    val copyBtn: String
    val copiedToast: String

    val queueAutoplayLabel: String
    val queueAutoplayHint: String
    val queueUserAddedBadge: String
    val queueAutoAddedBadge: String
    val queueLoadingAutoplay: String
    val playerSuggestionsBtn: String
    val suggestionsTitle: String
    val suggestionsUpNextHeader: String
    val suggestionsForYouHeader: String
    val suggestionsEmpty: String
    val suggestionsLoading: String
    val suggestionsRefreshDesc: String
    val settingsAutoplayLabel: String
    val settingsAutoplayDesc: String

    val statusPaused: String
    val queuePauseDownloadsBtn: String
    val queueResumeDownloadsBtn: String
    val queueDownloadsPausedBanner: String
    val downloadAlreadyDownloadedToast: String
    val downloadAllAlreadyDownloadedToast: String
    val downloadAlreadyQueuedToast: String
    val downloadAddedWhilePausedToast: String
    val downloadQueuedSkippedFormat: (Int, Int) -> String

    val saveCommunityPlaylistBtn: String
    val savePlaylistTitle: String
    val importToNewLocalPlaylistBtn: String
    val importToNewLocalPlaylistDesc: String
    val savePlaylistToGoogleLibraryBtn: String
    val savePlaylistToGoogleLibraryDesc: String
    val copyPlaylistToNewRemoteBtn: String
    val playlistSavedToLibraryToast: String
    val playlistImportedTracksToast: (Int, String) -> String
    val createPlaylistDestinationLabel: String
    val playlistCreatedToast: (String) -> String
    val playlistCreateFailedToast: String

    val allowMobileDataDownloadsLabel: String
    val allowMobileDataDownloadsDesc: String
    val downloadWaitingWifiBanner: String
    val downloadWaitingWifiToast: String
    val downloadWaitingWifiStatus: String

    val privateBrowsingLabel: String
    val privateBrowsingDesc: String
    val privateBrowsingBannerTitle: String
    val privateBrowsingBannerSubtitle: String
    val privateBrowsingExitBtn: String
    val privateBrowsingEnabledToast: String
    val privateBrowsingDisabledToast: String

    val settingsDiscordSection: String
    val discordConnectBtn: String
    val discordDisconnectBtn: String
    val discordConnectedAs: (String) -> String
    val discordConnectingMsg: String
    val discordNotConnectedDesc: String
    val discordRpcEnableLabel: String
    val discordRpcInPrivateLabel: String
    val discordRpcInPrivateDesc: String
    val discordStatusActive: String
    val discordStatusIdle: String
    val discordStatusHiddenPrivate: String
    val discordStatusDisabled: String
    val discordLoginSuccessToast: (String) -> String
    val discordLoginFailedToast: String

    val playerShareBtn: String
    val shareSheetTitle: String
    val copyLinkBtn: String
    val shareOtherAppsBtn: String
    val linkCopiedToast: String
    val defaultLinksTitle: String
    val defaultLinksDesc: String
    val defaultLinksBtn: String

    val playerChangeVideoBtn: String
    val playerChangeAudioBtn: String
    val counterpartPickerTitle: String
    val counterpartAudioTab: String
    val counterpartVideoTab: String
    val counterpartSearchHint: String
    val counterpartSearchingMsg: String
    val counterpartNoResults: String
    val counterpartStatusManual: String
    val counterpartStatusAuto: String
    val counterpartResetAutoBtn: String
    val counterpartCurrentBadge: String
    val counterpartVideoUpdatedToast: String
    val counterpartAudioUpdatedToast: String
    val counterpartResetToast: String

    val castBtnDesc: String
    val castSheetTitle: String
    val castSearchingDevices: String
    val castNoDevicesFound: String
    val castManualIpHint: String
    val castConnectBtn: String
    val castDisconnectBtn: String
    val castConnectingLabel: String
    fun castActiveOnDevice(deviceName: String): String
    val castVolumeLabel: String
    val castShowLyricsOnTvLabel: String
    val castRescanBtn: String
    val castManageBtn: String
    val castSyncSubtitleHint: String

    val castTvInstallSection: String
    val castTvInstallHelpToggle: String
    val castTvInstallSubtitle: String
    val castTvDownloaderCodeLabel: String
    val castTvCopyCodeBtn: String
    val castTvCopyApkLinkBtn: String
    val castTvDownloadApkBtn: String
    val castTvCodeCopiedToast: String
    val castTvLinkCopiedToast: String
    val castTvInstallStep1: String
    val castTvInstallStep2: String
    val castTvInstallStep3: String
    val castTvInstallStep4: String
    val castTvAutoUpdateNote: String

    val settingsSearchHint: String
    val settingsSearchEmpty: String
    val settingsCatAppearanceTitle: String
    val settingsCatAppearanceSubtitle: String
    val settingsCatPlayerTitle: String
    val settingsCatPlayerSubtitle: String
    val settingsCatDownloadsTitle: String
    val settingsCatDownloadsSubtitle: String
    val settingsCatAccountsTitle: String
    val settingsCatAccountsSubtitle: String
    val settingsCatCastTvTitle: String
    val settingsCatCastTvSubtitle: String
    val settingsCatSystemTitle: String
    val settingsCatSystemSubtitle: String
    val settingsPlayerPlaybackSection: String
    val settingsDownloadSpeedSection: String
    val settingsUpdateBadge: String
    val resumeAtLabel: (String) -> String

    val backgroundContentLoadingNotif: String
    val backgroundPlaylistLoadingNotif: String
    val backgroundLoadingTitle: String
    val backgroundLoadingUnrestricted: String
    val backgroundLoadingOptimized: String
    val backgroundLoadingDesc: String
    val backgroundLoadingAllowBtn: String
    val backgroundLoadingSettingsBtn: String

    val settingsVMTubeAccountSection: String
    val vmtubeAccountSubtitleDisconnected: String
    val vmtubeAccountSignedInAs: (String) -> String
    val vmtubeAccountLastSyncLabel: (String) -> String
    val vmtubeAccountNeverSynced: String
    val vmtubeAccountEmailLabel: String
    val vmtubeAccountPasswordLabel: String
    val vmtubeAccountSignInBtn: String
    val vmtubeAccountSignUpBtn: String
    val vmtubeAccountSignOutBtn: String
    val vmtubeAccountSyncNowBtn: String
    val vmtubeAccountSyncingLabel: String
    val vmtubeAccountLinkTvBtn: String
    val vmtubeAccountSessionSyncLabel: String
    val vmtubeAccountSessionSyncDesc: String
    val vmtubeAccountResumeCloudSessionBtn: String
    val vmtubeAccountLocalOnlyNote: String
    val vmtubeAccountEmailConfirmSent: String
    val vmtubeAccountSyncSuccessToast: String
    val vmtubeTvApproveDialogTitle: String
    val vmtubeTvApproveDialogDesc: String
    val vmtubeTvApproveCodeLabel: String
    val vmtubeTvApproveConfirmBtn: String
    val vmtubeTvApproveSuccessToast: (String) -> String
    val vmtubeTvApproveNeedSignInMsg: String

    val storageInternalLabel: String
    val storageRemovableLabel: String
    val storageChooseVolumeLabel: String
    val storageFreeSpaceFormat: (String) -> String
    val tvRemoteConnectedBadge: (Int) -> String
    val tvNowPlayingBtn: String
    val tvPrivateModeShort: String
    val tvQrScanHint: String
    val tvCodeExpireIn: (String) -> String
    val tvRegenerateCodeBtn: String
    val tvEmailLoginSection: String
    val tvWebViewTitleGoogle: String
    val tvWebViewTitleDiscord: String
    val tvWebViewCursorHint: String
    val tvWebViewBackBtn: String
    val tvWebViewDoneBtn: String
    val tvRemoteControlSection: String
    val tvRemoteControlEnableLabel: String
    val tvRemoteControlDesc: (String) -> String
    val tvSpeedBtn: (String) -> String
    val tvSubtitlesToggleBtn: String
    val tvSubtitlesOffLabel: String
    val tvLyricsToggleBtn: String
    val tvLyricsProviderBtn: String
    val tvChangeVideoBtn: String
    val tvChangeAudioBtn: String
    val tvSwitchToVideoBtn: String
    val tvSwitchToAudioBtn: String
    val tvSettingsGearBtn: String
    val tvQueueAndUpNextSection: String
    val tvRecommendationsSection: String
    val tvLongPressHint: String
    val tvPlayerControlsHint: String
    val tvBackBtn: String
    val tvPlayNowBtn: String
    val tvPlayBtn: String
    val tvPauseBtn: String
    val tvNextBtn: String
    val tvPrevBtn: String
    val tvShuffleBtn: String
    val tvRepeatBtn: String
    val tvPairWithPhoneQrBtn: String
    val tvManualWebViewLoginBtn: String
    val tvPairOverlayTitle: String
    val tvPairOverlayHint: String
    val tvPairPinLabel: String
    val tvPairAddressLabel: String
    val tvPairLocalOnlySecurityNote: String
    val tvPairSuccessToast: String
    val tvPairNoLanError: String
    val mobileSendAccountsToTvBtn: String
    val mobileTvTransferDialogTitle: String
    val mobileTvTransferHostLabel: String
    val mobileTvTransferPinLabel: String
    val mobileTvTransferSelectLabel: String
    val mobileTvTransferNotSignedInHint: String
    val mobileTvTransferConfirmBtn: String
    val mobileTvTransferSuccessToast: String
    val mobileTvTransferNothingSelectedError: String

    fun sponsorCategoryLabel(category: SponsorBlockCategory): String
}

object FrStrings : AppStrings {
    override val appName = "VMTube"
    override val navHome = "Accueil"
    override val navSearch = "Recherche"
    override val navLibrary = "Bibliothèque"
    override val navSettings = "Paramètres"

    override val modeYouTube = "YouTube"
    override val modeYouTubeMusic = "YT Music"
    override val homeRecommendedTitle = "Recommandés pour vous"
    override val homeRecommendedSubYouTube = "Tendances et suggestions vidéo"
    override val homeRecommendedSubMusic = "Titres, clips et mix musicaux"
    override val homeSignedInBanner = "Synchronisé avec votre compte Google"
    override val homeLocalBanner = "Mode local • Connectez Google pour vos recommandations"
    override val homeOfflineBanner = "Mode hors-ligne • Contenu disponible sur l'appareil"
    override val homeLocalShelfTitle = "Basé sur vos écoutes dans VMTube"
    override val homeBecauseYouWatched: (String) -> String = { title -> "Parce que vous avez regardé $title" }
    override val homeDownloadsShelfTitle = "Vos téléchargements hors-ligne"
    override val homeRecentHistoryShelfTitle = "Reprendre vos derniers visionnages"
    override val recoModeLabel = "Mode de recommandations"
    override val recoModeOnline = "En ligne"
    override val recoModeLocal = "Local / Hors-ligne"
    override val recoModeBoth = "Les deux"
    override val historySyncModeLabel = "Synchronisation de l'historique"
    override val historySyncLocal = "Local"
    override val historySyncGoogle = "Google"
    override val historySyncBoth = "Les deux"
    override val historySyncPromptTitle = "Synchroniser votre historique ?"
    override val historySyncPromptBody = "Choisissez où enregistrer ce que vous regardez et écoutez dans VMTube pour personnaliser vos recommandations :"
    override val historySyncLocalDesc = "Reste uniquement sur cet appareil et alimente les recommandations locales VMTube."
    override val historySyncGoogleDesc = "Envoie vos visionnages à YouTube / YT Music pour adapter vos recommandations Google."
    override val historySyncBothDesc = "Synchronise sur votre compte Google ET en local dans VMTube (recommandé)."
    override val historySyncPromptFooter = "Modifiable à tout moment dans Paramètres."
    override val homeEmptyTitle = "Impossible de charger le flux"
    override val homeEmptyBody = "Vérifiez votre connexion Internet puis réessayez."
    override val retryBtn = "Réessayer"
    override val refreshBtn = "Actualiser"

    override val searchHint = "Rechercher ou coller un lien (vidéo, playlist, mix)..."
    override val pasteLinkBtn = "Coller"
    override val clearBtn = "Effacer"
    override val searchBtn = "Rechercher"
    override val recentSearchesTitle = "Recherches récentes"
    override val detectedVideoChip = "Lien vidéo détecté"
    override val detectedPlaylistChip = "Lien playlist détecté"
    override val detectedMixChip = "Lien Mix YouTube détecté"
    override val openLinkDirectlyBtn = "Ouvrir directement"
    override val inspectDownloadBtn = "Télécharger"
    override val searchEmptyTitle = "Recherche YouTube & YT Music"
    override val searchEmptySub = "Tapez des mots-clés ou collez directement un lien vers une vidéo, une playlist ou un mix."
    override val noResultsTitle = "Aucun résultat trouvé"
    override val searchFilterAll = "Tous"
    override val searchFilterSongs = "Musiques"
    override val searchFilterVideos = "Vidéos"
    override val searchFilterPlaylists = "Playlists"
    override val searchFillSuggestionDesc = "Compléter la recherche"
    override val loadingMoreLabel = "Chargement de plus de contenus…"
    override val badgeMusicSong = "Musique"
    override val badgeMusicVideo = "Vidéo"

    override val playlistMixBadge = "Mix YouTube"
    override val playlistBadge = "Playlist"
    override val localPlaylistBadge = "Playlist locale"
    override val trackCountFormat: (Int) -> String = { count -> "$count élément(s)" }
    override val playAllBtn = "Tout lire"
    override val shufflePlayBtn = "Aléatoire"
    override val selectAllBtn = "Tout cocher"
    override val deselectAllBtn = "Tout décocher"
    override val downloadSelectedBtn: (Int) -> String = { n -> "Télécharger ($n)" }
    override val renamePlaylistBtn = "Renommer"
    override val deletePlaylistBtn = "Supprimer"

    override val libraryDownloadsTab = "Téléchargements"
    override val libraryQueueTab = "File"
    override val libraryHistoryTab = "Historique"
    override val libraryPlaylistsTab = "Playlists"
    override val downloadsEmptyTitle = "Aucun téléchargement"
    override val downloadsEmptySub = "Téléchargez des vidéos ou musiques pour les lire hors ligne dans le lecteur intégré."
    override val badgeAudioAndVideo = "Audio + Vidéo"
    override val badgeVideoOnly = "Vidéo"
    override val badgeAudioOnly = "Audio"
    override val playVideoBtn = "Lire vidéo"
    override val playAudioBtn = "Lire audio"
    override val downloadMissingAudio = "+ Télécharger Audio"
    override val downloadMissingVideo = "+ Télécharger Vidéo"
    override val deleteFilesBtn = "Supprimer"
    override val deleteConfirmTitle = "Supprimer ce média ?"
    override val deleteConfirmBody = "Les fichiers téléchargés associés seront retirés de la bibliothèque et du stockage."
    override val deleteChoiceTitle = "Que voulez-vous supprimer ?"
    override val deleteOnlyVideoOption = "Seulement la vidéo"
    override val deleteOnlyVideoSub = "Conserve la musique hors ligne"
    override val deleteOnlyAudioOption = "Seulement la musique"
    override val deleteOnlyAudioSub = "Conserve la vidéo hors ligne"
    override val deleteBothOption = "La vidéo et la musique"
    override val deleteBothSub = "Retire complètement ce contenu des téléchargements"
    override val deleteVideoBtn = "Supprimer la vidéo"
    override val deleteAudioBtn = "Supprimer la musique"
    override val deleteBothBtn = "Supprimer les deux"
    override val deletedVideoOnlyToast = "Vidéo supprimée (musique conservée)"
    override val deletedAudioOnlyToast = "Musique supprimée (vidéo conservée)"
    override val deletedDownloadToast = "Téléchargement supprimé"

    override val queueEmptyTitle = "File d'attente vide"
    override val queueEmptySub = "Les téléchargements en cours et terminés apparaîtront ici."
    override val queueClearFinishedBtn = "Nettoyer terminés"
    override val statusQueued = "En file"
    override val statusDownloading = "Téléchargement"
    override val statusProcessing = "Conversion / Métadonnées"
    override val statusDone = "Terminé"
    override val statusError = "Erreur"
    override val statusCancelled = "Annulé"
    override val cancelBtn = "Annuler"
    override val retryDownloadBtn = "Relancer"

    override val historyLocalTab = "Local"
    override val historyGoogleTab = "Compte Google"
    override val historyEmptyTitle = "Historique vide"
    override val historyEmptySub = "Les vidéos et musiques lues dans VMTube seront enregistrées ici."
    override val clearHistoryBtn = "Vider l'historique"
    override val playlistsLocalHeader = "Playlists locales"
    override val playlistsGoogleHeader = "Playlists Google / YouTube"
    override val googleLibraryEmptyHint = "Aucune playlist synchronisée — appuyez sur Actualiser ou reconnectez votre compte."
    override val likedVideosTitle = "Vidéos \"J'aime\""
    override val watchLaterTitle = "À regarder plus tard"
    override val likedMusicTitle = "Titres \"J'aime\""
    override val newPlaylistBtn = "Nouvelle playlist"
    override val playlistNameHint = "Nom de la playlist"
    override val createBtn = "Créer"
    override val saveBtn = "Enregistrer"
    override val addToPlaylistTitle = "Ajouter à une playlist"
    override val addedToPlaylistMsg: (String) -> String = { name -> "Ajouté à \"$name\"" }

    override val playerAudioMode = "Audio"
    override val playerVideoMode = "Vidéo"
    override val playerOfflineBadge = "Hors ligne"
    override val playerOnlineBadge = "Streaming"
    override val playerLoadingStream = "Extraction du flux..."
    override val playerSearchingCounterpart = "Recherche du clip / titre officiel..."
    override val playerSwitchingMode = "Bascule Audio / Vidéo..."
    override val playerNoDualOfflineHint = "Téléchargez l'autre version pour basculer hors ligne"
    override val playerQualityBtn = "Qualité"
    override val playerAudioTrackBtn = "Piste audio"
    override val playerSpeedBtn = "Vitesse"
    override val playerQueueBtn = "File"
    override val playerDownloadBtn = "Télécharger"
    override val playerSponsorSkippedMsg: (String) -> String = { cat -> "Segment $cat ignoré" }
    override val playerUndoSkipBtn = "Annuler le saut"
    override val playerSelectQualityTitle = "Qualité vidéo"
    override val playerSelectAudioTrackTitle = "Piste / Langue audio"
    override val playerSelectSpeedTitle = "Vitesse de lecture"
    override val playerUpNextTitle = "À suivre"
    override val playerLyricsBtn = "Paroles"
    override val lyricsLoading = "Recherche des paroles..."
    override val lyricsUnavailable = "Aucune parole trouvée"
    override val lyricsRomajiToggle = "Romaji"
    override val lyricsSaveOffline = "Enregistrer hors-ligne"
    override val lyricsSavedOffline = "Paroles hors-ligne"
    override val lyricsDeleteOffline = "Supprimer les paroles hors-ligne"
    override val lyricsDeleteConfirmTitle = "Supprimer les paroles hors-ligne ?"
    override val lyricsDeleteConfirmBody = "Les paroles enregistrées sur l'appareil pour ce titre seront supprimées."
    override val lyricsSyncSyllable = "Syllabe"
    override val lyricsSyncWord = "Mot"
    override val lyricsSyncLine = "Synchronisé"
    override val lyricsSyncPlain = "Texte"
    override val lyricsSelectSourceTitle = "Sources de paroles"
    override val lyricsSearchHint = "Rechercher un titre ou artiste..."
    override val lyricsSearchingAll = "Recherche dans les bases de paroles..."
    override val lyricsNoCandidates = "Aucune autre version trouvée"
    override val lyricsChooseSourceBtn = "Choisir source"
    override val likeBtn = "J'aime"
    override val dislikeBtn = "Je n'aime pas"
    override val likedAddedToast = "Ajouté à vos \"J'aime\""
    override val likedRemovedToast = "Retiré de vos \"J'aime\""
    override val dislikedToast = "Marqué \"Je n'aime pas\""
    override val signInToRateToast = "Connectez votre compte Google pour aimer"
    override val playlistTabLocal = "Local"
    override val playlistTabYouTube = "YouTube"
    override val playlistTabYtMusic = "YT Music"
    override val signInToUseRemotePlaylists = "Connectez votre compte Google pour accéder à vos playlists YouTube et YT Music."
    override val noRemotePlaylistsHint = "Aucune playlist modifiable trouvée sur ce compte."
    override val playlistAddFailedToast = "Impossible d'ajouter à cette playlist"
    override val playNextBtn = "Lire ensuite"
    override val addToQueueBtn = "Ajouter à la file d'attente"
    override val addedToQueueNextToast = "Sera lu ensuite"
    override val addedToQueueEndToast = "Ajouté à la file d'attente"
    override val playlistAddedToQueueToast: (Int) -> String = { n -> "$n titres ajoutés à la file" }
    override val shareLinkBtn = "Partager le lien"
    override val swipeToQueueLabel = "Lire ensuite"
    override val pipBtnDesc = "Image dans l'image (PiP)"
    override val playerLockScreenDesc = "Verrouiller l'écran"
    override val playerScreenLocked = "Écran verrouillé"
    override val playerUnlockScreen = "Déverrouiller"
    override val playerSpeed2xBadge = "2x"
    override val playerZoomFill = "Rempli"
    override val playerZoomFit = "Format original"
    override val playerBrightnessLabel = "Luminosité"
    override val playerVolumeLabel = "Volume"
    override val queueLockedLabel = "Verrouillée"
    override val queueUnlockedLabel = "Déverrouillée"
    override val queueLockedHint = "Déverrouillez pour réorganiser ou retirer des titres"
    override val queueUnlockedHint = "Déplacez ou retirez des titres de la file"
    override val queueMoveUpDesc = "Monter dans la file"
    override val queueMoveDownDesc = "Descendre dans la file"
    override val queueRemoveItemDesc = "Retirer de la file"
    override val googleSessionExpiredHint = "Session Google expirée — reconnectez votre compte dans Paramètres."
    override val playerSubtitlesBtn = "Sous-titres"
    override val subtitlesOff = "Désactivés"
    override val subtitlesAutoSuffix = "(auto)"
    override val subtitlesNoneAvailable = "Aucun sous-titre disponible"

    override val downloadSheetTitle = "Options de téléchargement"
    override val downloadSheetBatchTitle: (Int) -> String = { n -> "Téléchargement groupé ($n éléments)" }
    override val downloadModeVideo = "Vidéo"
    override val downloadModeAudio = "Audio"
    override val downloadModeBoth = "Les deux (Audio + Vidéo)"
    override val videoSettingsHeader = "Paramètres Vidéo"
    override val audioSettingsHeader = "Paramètres Audio"
    override val resolutionLabel = "Résolution vidéo"
    override val containerLabel = "Format conteneur"
    override val audioFormatLabel = "Format audio"
    override val audioBitrateLabel = "Qualité / Débit audio"
    override val losslessLabel = "Sans perte (Lossless)"
    override val embedMetadataLabel = "Métadonnées (Titre, Artiste, Album, Année)"
    override val embedThumbnailLabel = "Miniature / Pochette d'album HD"
    override val embedSubsLabel = "Intégrer les sous-titres (FR/EN)"
    override val downloadLyricsLabel = "Télécharger les paroles (hors-ligne)"
    override val audioTrackLanguageLabel = "Langue audio préférée"
    override val audioTrackAuto = "Par défaut / Automatique"
    override val customFileNameLabel = "Nom de fichier personnalisé (optionnel)"
    override val sponsorBlockCutDownloadLabel = "Couper les segments SponsorBlock"
    override val downloadLocationLabel = "Emplacement d'enregistrement"
    override val chooseFolderBtn = "Choisir un dossier"
    override val dontAskLocationAgain = "Ne plus me demander l'emplacement"
    override val dontAskFormatQualityAgain = "Ne plus me demander le format et la qualité"
    override val startDownloadBtn = "Lancer le téléchargement"
    override val startBothDownloadsBtn = "Télécharger Audio + Vidéo"
    override val downloadQueuedToast = "Ajouté à la file de téléchargement"

    override val settingsTitle = "Paramètres"
    override val settingsGoogleSection = "Compte Google & Synchronisation"
    override val googleSignedInAs: (String) -> String = { name -> "Connecté en tant que $name" }
    override val googleLocalModeTitle = "Mode local actif (non connecté)"
    override val googleLocalModeDesc = "Connectez votre compte Google pour synchroniser recommandations, historique et playlists YouTube sans gérer de cookies."
    override val googleSignInBtn = "Se connecter avec Google"
    override val googleSignOutBtn = "Se déconnecter"
    override val googleSyncNowBtn = "Synchroniser"
    override val googleLoginTitle = "Connexion Google"
    override val googleLoginHint = "Connectez-vous à Google / YouTube puis patientez un instant."
    override val googleLoginDoneBtn = "Valider"

    override val settingsDownloadLocationSection = "Emplacement, Format & Qualité"
    override val currentFolderLabel = "Dossier de téléchargement"
    override val askLocationEveryTime = "Toujours demander l'emplacement"
    override val askFormatQualityEveryTime = "Toujours demander le format et la qualité"
    override val defaultDownloadPrefsTitle = "Valeurs par défaut (quand la demande est désactivée)"
    override val defaultDownloadModeLabel = "Mode par défaut"

    override val settingsAppearanceSection = "Apparence & Langue"
    override val languageLabel = "Langue de l'interface"
    override val languageFr = "Français"
    override val languageEn = "English"
    override val themeLabel = "Thème"
    override val themeSystem = "Système"
    override val themeDark = "Sombre"
    override val themeLight = "Clair"
    override val colorThemeLabel = "Thème de couleurs"
    override val colorThemeHint = "Choisissez une ambiance colorée pour toute l'application."
    override val colorThemeName: (AppColorTheme) -> String = { theme ->
        when (theme) {
            AppColorTheme.CRIMSON_PULSE -> "Crimson Pulse"
            AppColorTheme.AMETHYST_VIBE -> "Amethyst Vibe"
            AppColorTheme.OCEAN_NEON -> "Ocean Neon"
            AppColorTheme.EMERALD_GROOVE -> "Emerald Groove"
            AppColorTheme.SUNSET_AMBER -> "Sunset Amber"
            AppColorTheme.ROSE_VELVET -> "Rose Velvet"
            AppColorTheme.MIDNIGHT_MONO -> "Midnight Mono"
        }
    }
    override val swipeNextHint = "Suivant"
    override val swipePreviousHint = "Précédent"
    override val dynamicColorLabel = "Couleurs dynamiques Material You"
    override val adaptiveThemeLabel = "Thème adaptatif (Pochette / Miniature)"
    override val adaptiveThemeDesc = "Adapte automatiquement les couleurs de l'interface à la pochette de la musique ou à la miniature vidéo en cours."
    override val animatedPlayerBgLabel = "Fond animé du lecteur"
    override val animatedPlayerBgDesc = "Affiche un dégradé multicolore animé façon Apple Music adapté à la pochette ou miniature dans le lecteur agrandi."
    override val downloadProtectionTitle = "Protection des téléchargements"
    override val downloadProtectionMusicLabel = "Musiques (Audio)"
    override val downloadProtectionVideoLabel = "Vidéos"
    override val downloadModeUnprotected = "Non protégé"
    override val downloadModeProtected = "Protégé"
    override val protectedAudioDescOn = "Stockage privé dans VMTube : vos musiques restent masquées dans vos lecteurs audio externes."
    override val protectedAudioDescOff = "Stockage public (Music/VMTube) : vos musiques apparaissent dans vos applis de musique."
    override val protectedVideoDescOn = "Stockage privé dans VMTube : vos vidéos restent masquées dans votre Galerie / Albums."
    override val protectedVideoDescOff = "Stockage public (Movies/VMTube) : vos vidéos apparaissent dans votre Galerie / Albums."
    override val protectMusicDownloadCheck = "Mode protégé (masquer des applis de musique)"
    override val protectVideoDownloadCheck = "Mode protégé (masquer de l'album / Galerie)"
    override val protectedStorageLocationLabel = "Stockage privé protégé (VMTube uniquement)"
    override val defaultPublicFoldersLabel = "Dossiers publics (Music/VMTube & Movies/VMTube)"
    override val resetDefaultFolderBtn = "Par défaut"
    override val badgeProtected = "Protégé"

    override val settingsEngineSection = "Moteur & Lecture en streaming"
    override val maxConcurrentDownloadsLabel = "Téléchargements simultanés"
    override val concurrentFragmentsLabel = "Fragments parallèles"
    override val concurrentFragmentsHint = "4 recommandé pour éviter les blocages HTTP 429."
    override val previewVideoQualityLabel = "Qualité vidéo par défaut (lecteur)"
    override val previewAudioQualityLabel = "Qualité audio par défaut (lecteur)"
    override val qualityBest = "Meilleure disponible"
    override val qualityMedium = "Moyenne"
    override val qualityLow = "Économie de données"
    override val preloadNextLabel = "Préchargement du média suivant"
    override val preloadNextOff = "Désactivé"
    override val preloadNextMinute = "1 min"
    override val preloadNextHint: (Int, Int) -> String = { preload, crossfade ->
        when {
            preload <= 0 && crossfade <= 0 ->
                "Désactivé — le titre suivant charge à la fin de la lecture."
            preload <= 0 && crossfade > 0 ->
                "Préparation automatique juste avant le fondu (${crossfade}s)."
            preload > 0 && crossfade <= 0 ->
                "Précharge automatiquement la vidéo ou musique suivante ${if (preload == 60) "1 min" else "${preload}s"} avant la fin."
            else ->
                "Précharge ${if (preload == 60) "1 min" else "${preload}s"} avant la fin en vidéo, et ${preload + crossfade}s avant la fin en audio (${preload}s + ${crossfade}s de fondu)."
        }
    }
    override val crossfadeLabel = "Transition fluide (fondu audio)"
    override val crossfadeOff = "Désactivé"
    override val crossfadeSecondsValue: (Int) -> String = { s -> "${s}s" }
    override val crossfadeHint = "Baisse progressivement le morceau en cours et augmente le suivant sur les dernières secondes (mode Audio / Musique)."

    override val settingsSponsorBlockSection = "SponsorBlock"
    override val sponsorBlockEnableLabel = "Activer SponsorBlock (lecteur & téléchargements)"
    override val sponsorBlockSkipModeLabel = "Mode de saut pendant la lecture"
    override val sponsorBlockSkipModeAuto = "Automatique"
    override val sponsorBlockSkipModePrompt = "Demander (bouton Passer)"
    override val sponsorBlockSkipNowBtn: (String) -> String = { cat -> "Passer ($cat)" }
    override val sponsorBlockDismissPromptBtn = "Ignorer"
    override val sponsorBlockAccurateCutLabel = "Coupe précise lors du téléchargement (ré-encodage)"
    override val sponsorBlockCategoriesLabel = "Catégories à ignorer / couper"

    override val settingsLyricsSection = "Paroles & API Musixmatch"
    override val musixmatchApiKeyLabel = "Clé API Musixmatch (optionnelle)"
    override val musixmatchApiKeyHint = "Collez votre clé developer.musixmatch.com"
    override val musixmatchApiKeyDesc = "Ajoute l'API officielle Musixmatch (RichSync mot-à-mot, LRC et texte) en plus de LyricsPlus, Kugou, NetEase, LRCLIB et YouTube Music."
    override val musixmatchApiKeySaved = "Clé API Musixmatch enregistrée"

    override val settingsUpdatesSection = "Mises à jour de l'application"
    override val currentVersionLabel = "Version installée"
    override val autoCheckUpdatesLabel = "Vérifier automatiquement au lancement"
    override val updateSourceUrlLabel = "Source des mises à jour"
    override val updateSourceUrlHint = "https://apt.izzysoft.de/fdroid/repo ou URL GitHub/Codeberg"
    override val updateSourceSavedToast = "Source de mise à jour enregistrée"
    override val updateSourceDesc = "Compatible IzzyOnDroid / F-Droid, Codeberg Releases, GitHub Releases (et GitHub Store / Obtainium) ou manifeste JSON."
    override val checkUpdatesNowBtn = "Vérifier maintenant"
    override val checkingUpdatesMsg = "Vérification en cours..."
    override val appUpToDateMsg = "VMTube est à jour"
    override val updateAvailableTitle = "Mise à jour disponible"
    override val updateAvailableBanner: (String) -> String = { v -> "Nouvelle version v$v disponible" }
    override val updateChangelogHeader = "Nouveautés"
    override val updateNoChangelog = "Aucune note de version fournie."
    override val updateDownloadInstallBtn = "Télécharger et installer"
    override val updateInstallNowBtn = "Installer maintenant"
    override val updateDownloadingMsg = "Téléchargement de l'APK..."
    override val updateVerifyingMsg = "Vérification de l'intégrité (SHA-256)..."
    override val updateLaterBtn = "Plus tard"
    override val updateIgnoreVersionBtn = "Ignorer cette version"
    override val updateOpenReleasePageBtn = "Page de release"
    override val updateInstallPermissionHint = "Autorisez « Installer des applications inconnues » pour VMTube dans les paramètres Android, puis appuyez sur Installer."

    override val settingsMaintenanceSection = "Moteur yt-dlp, FFmpeg & Journaux"
    override val ytdlpStatusLabel = "Moteur yt-dlp"
    override val ffmpegStatusLabel = "FFmpeg"
    override val statusReady = "Prêt"
    override val statusInitializing = "Initialisation..."
    override val statusUnavailable = "Indisponible"
    override val updateYtdlpBtn = "Mettre à jour yt-dlp"
    override val updatingYtdlpMsg = "Mise à jour de yt-dlp en cours..."
    override val viewLogsBtn = "Voir les journaux (Logs)"

    override val logsTitle = "Journaux & Diagnostics"
    override val logsAppTab = "Application"
    override val logsCrashTab = "Crashs"
    override val logsEmpty = "Aucune entrée dans ce journal."
    override val copyBtn = "Copier"
    override val copiedToast = "Copié dans le presse-papiers"

    override val queueAutoplayLabel = "Lecture auto"
    override val queueAutoplayHint = "Ajoute automatiquement des titres/vidéos similaires"
    override val queueUserAddedBadge = "Ajouté"
    override val queueAutoAddedBadge = "Auto"
    override val queueLoadingAutoplay = "Recherche de la suite…"
    override val playerSuggestionsBtn = "Suggestions"
    override val suggestionsTitle = "Suggestions"
    override val suggestionsUpNextHeader = "À suivre"
    override val suggestionsForYouHeader = "Vidéos et titres similaires"
    override val suggestionsEmpty = "Aucune suggestion disponible pour le moment."
    override val suggestionsLoading = "Chargement des suggestions…"
    override val suggestionsRefreshDesc = "Actualiser les suggestions"
    override val settingsAutoplayLabel = "Ajout automatique à la file (Autoplay)"
    override val settingsAutoplayDesc = "Ajoute automatiquement des musiques ou vidéos similaires à la suite selon votre algorithme"

    override val statusPaused = "En pause"
    override val queuePauseDownloadsBtn = "Mettre en pause"
    override val queueResumeDownloadsBtn = "Reprendre"
    override val queueDownloadsPausedBanner = "File de téléchargement en pause"
    override val downloadAlreadyDownloadedToast = "Déjà téléchargé"
    override val downloadAllAlreadyDownloadedToast = "Tous les éléments sont déjà téléchargés"
    override val downloadAlreadyQueuedToast = "Déjà dans la file de téléchargement"
    override val downloadAddedWhilePausedToast = "Ajouté à la file (en pause)"
    override val downloadQueuedSkippedFormat: (Int, Int) -> String = { added, skipped ->
        "$added ajouté(s) • $skipped déjà téléchargé(s) ignoré(s)"
    }

    override val saveCommunityPlaylistBtn = "Enregistrer la playlist"
    override val savePlaylistTitle = "Enregistrer la playlist"
    override val importToNewLocalPlaylistBtn = "Importer en nouvelle playlist locale"
    override val importToNewLocalPlaylistDesc = "Copie tous les titres dans une nouvelle playlist hors-ligne VMTube"
    override val savePlaylistToGoogleLibraryBtn = "Enregistrer dans ma bibliothèque"
    override val savePlaylistToGoogleLibraryDesc = "Ajoute directement cette playlist communautaire à votre compte YouTube / YT Music"
    override val copyPlaylistToNewRemoteBtn = "Copier dans une nouvelle playlist"
    override val playlistSavedToLibraryToast = "Playlist enregistrée dans votre bibliothèque"
    override val playlistImportedTracksToast: (Int, String) -> String = { count, title ->
        "$count titre(s) ajouté(s) à « $title »"
    }
    override val createPlaylistDestinationLabel = "Destination"
    override val playlistCreatedToast: (String) -> String = { title ->
        "Playlist « $title » créée"
    }
    override val playlistCreateFailedToast = "Impossible de créer la playlist"

    override val allowMobileDataDownloadsLabel = "Télécharger avec les données mobiles"
    override val allowMobileDataDownloadsDesc = "Désactivé par défaut pour préserver votre forfait 4G/5G (attente automatique du Wi-Fi)"
    override val downloadWaitingWifiBanner = "En attente du Wi-Fi (téléchargement sur données mobiles désactivé)"
    override val downloadWaitingWifiToast = "Ajouté à la file • En attente d'une connexion Wi-Fi"
    override val downloadWaitingWifiStatus = "En attente du Wi-Fi"

    override val privateBrowsingLabel = "Navigation privée"
    override val privateBrowsingDesc = "Parcourir et lire sans enregistrer l'historique, les recherches ni influencer vos recommandations"
    override val privateBrowsingBannerTitle = "Navigation privée activée"
    override val privateBrowsingBannerSubtitle = "Historique, recherches et recommandations désactivés"
    override val privateBrowsingExitBtn = "Quitter"
    override val privateBrowsingEnabledToast = "Navigation privée activée"
    override val privateBrowsingDisabledToast = "Navigation privée désactivée"

    override val settingsDiscordSection = "Discord Rich Presence (OAuth2)"
    override val discordConnectBtn = "Connecter avec Discord"
    override val discordDisconnectBtn = "Déconnecter"
    override val discordConnectedAs: (String) -> String = { name -> "Connecté en tant que $name" }
    override val discordConnectingMsg = "Connexion à Discord en cours…"
    override val discordNotConnectedDesc = "Affichez en temps réel ce que vous écoutez ou regardez sur votre profil Discord (logo VMTube, titre, créateur/album, pause)."
    override val discordRpcEnableLabel = "Activer l'affichage Discord RPC"
    override val discordRpcInPrivateLabel = "Activer le RPC en Navigation privée"
    override val discordRpcInPrivateDesc = "Affiche quand même le statut Discord lorsque le mode navigation privée est actif"
    override val discordStatusActive = "Statut Discord actif"
    override val discordStatusIdle = "En ligne sur VMTube"
    override val discordStatusHiddenPrivate = "Masqué (Navigation privée)"
    override val discordStatusDisabled = "Affichage désactivé"
    override val discordLoginSuccessToast: (String) -> String = { name ->
        "Compte Discord connecté : $name"
    }
    override val discordLoginFailedToast = "Échec de la connexion Discord OAuth2"

    override val playerShareBtn = "Partager"
    override val shareSheetTitle = "Partager le lien"
    override val copyLinkBtn = "Copier le lien"
    override val shareOtherAppsBtn = "Partager vers d'autres applis"
    override val linkCopiedToast = "Lien copié dans le presse-papiers"
    override val defaultLinksTitle = "Ouvrir les liens YouTube / YT Music"
    override val defaultLinksDesc = "Autorisez VMTube à ouvrir les liens YouTube, YouTube Music et youtu.be depuis d'autres applications."
    override val defaultLinksBtn = "Configurer « Ouvrir par défaut »"

    override val playerChangeVideoBtn = "Changer la vidéo"
    override val playerChangeAudioBtn = "Changer l'audio"
    override val counterpartPickerTitle = "Version Audio / Vidéo associée"
    override val counterpartAudioTab = "Audio associé"
    override val counterpartVideoTab = "Vidéo associée"
    override val counterpartSearchHint = "Rechercher un titre, un clip ou coller un lien..."
    override val counterpartSearchingMsg = "Recherche de correspondances…"
    override val counterpartNoResults = "Aucun résultat trouvé. Essayez une autre recherche ou collez un lien YouTube."
    override val counterpartStatusManual = "Association manuelle active"
    override val counterpartStatusAuto = "Association automatique"
    override val counterpartResetAutoBtn = "Réinitialiser (Auto)"
    override val counterpartCurrentBadge = "Actuel"
    override val counterpartVideoUpdatedToast = "Vidéo associée mise à jour"
    override val counterpartAudioUpdatedToast = "Audio associé mis à jour"
    override val counterpartResetToast = "Association réinitialisée en mode automatique"

    override val castBtnDesc = "Diffuser sur la TV"
    override val castSheetTitle = "Diffuser sur Android TV"
    override val castSearchingDevices = "Recherche de récepteurs VMTube TV sur le Wi-Fi…"
    override val castNoDevicesFound = "Aucun téléviseur détecté automatiquement sur ce réseau."
    override val castManualIpHint = "Adresse IP de la TV (ex: 192.168.1.42)"
    override val castConnectBtn = "Connecter"
    override val castDisconnectBtn = "Déconnecter"
    override val castConnectingLabel = "Connexion…"
    override fun castActiveOnDevice(deviceName: String) = "Cast en cours sur $deviceName"
    override val castVolumeLabel = "Volume TV"
    override val castShowLyricsOnTvLabel = "Paroles sur la TV"
    override val castRescanBtn = "Actualiser"
    override val castManageBtn = "Gérer"
    override val castSyncSubtitleHint = "Audio, vidéo, sous-titres et fondu synchronisés avec le téléphone."

    override val castTvInstallSection = "Application Android TV (VMTube Cast)"
    override val castTvInstallHelpToggle = "Comment installer VMTube Cast sur la TV ?"
    override val castTvInstallSubtitle = "Installez l'application compagnon VMTube Cast sur Android TV, Google TV ou Fire TV pour diffuser musiques, vidéos, paroles et fondus enchaînés."
    override val castTvDownloaderCodeLabel = "Code Downloader (AFTVnews)"
    override val castTvCopyCodeBtn = "Copier"
    override val castTvCopyApkLinkBtn = "Copier le lien APK"
    override val castTvDownloadApkBtn = "Télécharger l'APK"
    override val castTvCodeCopiedToast = "Code Downloader 3565918 copié"
    override val castTvLinkCopiedToast = "Lien APK VMTube Cast copié"
    override val castTvInstallStep1 = "1. Installez « Downloader by AFTVnews » depuis le Play Store sur votre TV."
    override val castTvInstallStep2 = "2. Ouvrez Downloader et saisissez le code 3565918 (ou l'URL directe APK)."
    override val castTvInstallStep3 = "3. Autorisez « Sources inconnues » pour Downloader puis installez VMTube Cast."
    override val castTvInstallStep4 = "4. Lancez VMTube Cast sur le même Wi-Fi que votre téléphone, puis appuyez sur l'icône Cast."
    override val castTvAutoUpdateNote = "Les futures mises à jour de VMTube Cast s'installent ensuite directement depuis le menu de la TV."

    override val settingsSearchHint = "Rechercher un paramètre..."
    override val settingsSearchEmpty = "Aucun paramètre trouvé"
    override val settingsCatAppearanceTitle = "Apparence"
    override val settingsCatAppearanceSubtitle = "Langue, thème, couleurs, thème adaptatif, fond animé"
    override val settingsCatPlayerTitle = "Lecteur"
    override val settingsCatPlayerSubtitle = "Qualité, lecture auto, préchargement, fondu, SponsorBlock, paroles"
    override val settingsCatDownloadsTitle = "Téléchargements et stockage"
    override val settingsCatDownloadsSubtitle = "Dossiers, mode protégé, formats par défaut, vitesse"
    override val settingsCatAccountsTitle = "Comptes et confidentialité"
    override val settingsCatAccountsSubtitle = "Compte Google, historique, navigation privée, Discord RPC"
    override val settingsCatCastTvTitle = "Cast et TV"
    override val settingsCatCastTvSubtitle = "Installer VMTube Cast sur Android TV / Google TV"
    override val settingsCatSystemTitle = "Mises à jour et système"
    override val settingsCatSystemSubtitle = "Mises à jour app et yt-dlp, journaux, liens par défaut"
    override val settingsPlayerPlaybackSection = "Lecture & Transitions"
    override val settingsDownloadSpeedSection = "Vitesse & Moteur de téléchargement"
    override val settingsUpdateBadge = "MàJ"
    override val resumeAtLabel: (String) -> String = { time -> "Reprendre à $time" }

    override val backgroundContentLoadingNotif = "Chargement du contenu en cours…"
    override val backgroundPlaylistLoadingNotif = "Chargement de la playlist en cours…"
    override val backgroundLoadingTitle = "Activité en arrière-plan"
    override val backgroundLoadingUnrestricted = "Sans restriction"
    override val backgroundLoadingOptimized = "Optimisée (peut couper le chargement)"
    override val backgroundLoadingDesc = "Autorisez VMTube à fonctionner sans restriction de batterie pour éviter qu'Android / HyperOS coupe la lecture, le préchargement ou les playlists quand vous quittez l'application."
    override val backgroundLoadingAllowBtn = "Autoriser en arrière-plan"
    override val backgroundLoadingSettingsBtn = "Paramètres batterie"

    override val settingsVMTubeAccountSection = "Compte VMTube (Sync Cloud)"
    override val vmtubeAccountSubtitleDisconnected = "Synchronisez votre historique, playlists, progression et préférences entre vos appareils (Téléphone, TV, PC)."
    override val vmtubeAccountSignedInAs: (String) -> String = { email -> "Connecté : $email" }
    override val vmtubeAccountLastSyncLabel: (String) -> String = { value -> "Dernière synchro : $value" }
    override val vmtubeAccountNeverSynced = "Pas encore synchronisé"
    override val vmtubeAccountEmailLabel = "Adresse e-mail"
    override val vmtubeAccountPasswordLabel = "Mot de passe (min. 6 caractères)"
    override val vmtubeAccountSignInBtn = "Se connecter"
    override val vmtubeAccountSignUpBtn = "Créer un compte"
    override val vmtubeAccountSignOutBtn = "Déconnexion"
    override val vmtubeAccountSyncNowBtn = "Synchroniser"
    override val vmtubeAccountSyncingLabel = "Synchronisation en cours…"
    override val vmtubeAccountLinkTvBtn = "Connecter une TV"
    override val vmtubeAccountSessionSyncLabel = "Handoff de lecture entre appareils"
    override val vmtubeAccountSessionSyncDesc = "Partage la piste en cours et la file d'attente entre votre téléphone, votre TV et votre PC."
    override val vmtubeAccountResumeCloudSessionBtn = "Charger la session distante"
    override val vmtubeAccountLocalOnlyNote = "Vos cookies Google, tokens Discord, clé Musixmatch et fichiers téléchargés restent strictement sur cet appareil."
    override val vmtubeAccountEmailConfirmSent = "Compte créé ! Vérifiez votre boîte e-mail pour confirmer votre adresse, puis connectez-vous."
    override val vmtubeAccountSyncSuccessToast = "Synchronisation VMTube terminée"
    override val vmtubeTvApproveDialogTitle = "Connecter un appareil TV"
    override val vmtubeTvApproveDialogDesc = "Saisissez le code à 6 caractères affiché sur votre TV ou Fire TV pour autoriser la connexion à votre compte VMTube."
    override val vmtubeTvApproveCodeLabel = "Code TV (6 caractères)"
    override val vmtubeTvApproveConfirmBtn = "Autoriser cet appareil"
    override val vmtubeTvApproveSuccessToast: (String) -> String = { device -> "$device connecté au compte VMTube" }
    override val vmtubeTvApproveNeedSignInMsg = "Connectez-vous d'abord à votre compte VMTube dans Paramètres > Comptes pour autoriser une TV."

    override val storageInternalLabel = "Stockage interne (Téléchargements)"
    override val storageRemovableLabel = "Stockage externe / USB"
    override val storageChooseVolumeLabel = "Volume de stockage des téléchargements"
    override val storageFreeSpaceFormat: (String) -> String = { space -> "$space libre" }
    override val tvRemoteConnectedBadge: (Int) -> String = { n -> "Contrôle mobile ($n)" }
    override val tvNowPlayingBtn = "Lecture en cours"
    override val tvPrivateModeShort = "Privé"
    override val tvQrScanHint = "Scannez ce QR code ou entrez ce code sur votre téléphone dans VMTube > Paramètres > Comptes > Connecter une TV :"
    override val tvCodeExpireIn: (String) -> String = { t -> "Expire dans $t" }
    override val tvRegenerateCodeBtn = "Nouveau code"
    override val tvEmailLoginSection = "Ou connexion classique (e-mail & mot de passe)"
    override val tvWebViewTitleGoogle = "Connexion Google / YouTube (TV)"
    override val tvWebViewTitleDiscord = "Connexion Discord (TV)"
    override val tvWebViewCursorHint = "Flèches = curseur • OK = cliquer • Retour = page précédente"
    override val tvWebViewBackBtn = "Fermer"
    override val tvWebViewDoneBtn = "Terminé"
    override val tvRemoteControlSection = "Contrôle à distance depuis VMTube mobile"
    override val tvRemoteControlEnableLabel = "Autoriser le contrôle à distance (style Cast)"
    override val tvRemoteControlDesc: (String) -> String = { addr -> "Découverte locale automatique + IP manuelle : $addr" }
    override val tvSpeedBtn: (String) -> String = { s -> "Vitesse $s" }
    override val tvSubtitlesToggleBtn = "Sous-titres"
    override val tvSubtitlesOffLabel = "Désactivés"
    override val tvLyricsToggleBtn = "Paroles"
    override val tvLyricsProviderBtn = "Fournisseur paroles"
    override val tvChangeVideoBtn = "Changer la vidéo"
    override val tvChangeAudioBtn = "Changer l'audio"
    override val tvSwitchToVideoBtn = "Passer en Vidéo"
    override val tvSwitchToAudioBtn = "Passer en Audio"
    override val tvSettingsGearBtn = "Paramètres"
    override val tvQueueAndUpNextSection = "File d'attente & À suivre"
    override val tvRecommendationsSection = "Recommandations"
    override val tvLongPressHint = "Appui long sur OK ou touche Menu pour plus d'options"
    override val tvPlayerControlsHint = "OK / Flèches pour les contrôles • Bas pour la file et suggestions"
    override val tvBackBtn = "Retour"
    override val tvPlayNowBtn = "Lire maintenant"
    override val tvPlayBtn = "Lecture"
    override val tvPauseBtn = "Pause"
    override val tvNextBtn = "Suivant"
    override val tvPrevBtn = "Précédent"
    override val tvShuffleBtn = "Aléatoire"
    override val tvRepeatBtn = "Répéter"
    override val tvPairWithPhoneQrBtn = "Connecter par QR (Téléphone)"
    override val tvManualWebViewLoginBtn = "Connexion manuelle (WebView)"
    override val tvPairOverlayTitle = "Connecter avec votre téléphone"
    override val tvPairOverlayHint = "Scannez ce QR code avec votre téléphone (même Wi-Fi) pour transférer Google et/ou Discord depuis VMTube Mobile."
    override val tvPairPinLabel = "Code PIN manuel"
    override val tvPairAddressLabel = "Adresse TV"
    override val tvPairLocalOnlySecurityNote = "Transfert direct sur votre Wi-Fi local uniquement (jamais stocké sur un serveur)."
    override val tvPairSuccessToast = "Compte(s) connecté(s) depuis le téléphone"
    override val tvPairNoLanError = "Aucune adresse Wi-Fi/Ethernet locale détectée sur la TV."
    override val mobileSendAccountsToTvBtn = "Envoyer Google / Discord vers une TV"
    override val mobileTvTransferDialogTitle = "Transférer vers VMTube TV"
    override val mobileTvTransferHostLabel = "Adresse IP de la TV (ex. 192.168.1.42)"
    override val mobileTvTransferPinLabel = "Code PIN affiché sur la TV"
    override val mobileTvTransferSelectLabel = "Comptes à transférer :"
    override val mobileTvTransferNotSignedInHint = "Non connecté sur ce téléphone"
    override val mobileTvTransferConfirmBtn = "Envoyer vers la TV"
    override val mobileTvTransferSuccessToast = "Compte(s) transféré(s) vers la TV"
    override val mobileTvTransferNothingSelectedError = "Sélectionnez au moins un compte connecté."

    override fun sponsorCategoryLabel(category: SponsorBlockCategory): String = when (category) {
        SponsorBlockCategory.SPONSOR -> "Sponsor"
        SponsorBlockCategory.INTRO -> "Intro"
        SponsorBlockCategory.OUTRO -> "Outro"
        SponsorBlockCategory.SELFPROMO -> "Auto-promo"
        SponsorBlockCategory.INTERACTION -> "Rappel d'abonnement"
        SponsorBlockCategory.MUSIC_OFFTOPIC -> "Hors-musique (Clips)"
    }
}

object EnStrings : AppStrings {
    override val appName = "VMTube"
    override val navHome = "Home"
    override val navSearch = "Search"
    override val navLibrary = "Library"
    override val navSettings = "Settings"

    override val modeYouTube = "YouTube"
    override val modeYouTubeMusic = "YT Music"
    override val homeRecommendedTitle = "Recommended for you"
    override val homeRecommendedSubYouTube = "Trending & video picks"
    override val homeRecommendedSubMusic = "Tracks, music videos & mixes"
    override val homeSignedInBanner = "Synced with your Google account"
    override val homeLocalBanner = "Local mode • Sign in with Google for personalized feeds"
    override val homeOfflineBanner = "Offline mode • Showing content available on device"
    override val homeLocalShelfTitle = "Based on your VMTube watch history"
    override val homeBecauseYouWatched: (String) -> String = { title -> "Because you watched $title" }
    override val homeDownloadsShelfTitle = "Your offline downloads"
    override val homeRecentHistoryShelfTitle = "Jump back in"
    override val recoModeLabel = "Recommendations mode"
    override val recoModeOnline = "Online"
    override val recoModeLocal = "Local / Offline"
    override val recoModeBoth = "Both"
    override val historySyncModeLabel = "Watch history sync"
    override val historySyncLocal = "Local"
    override val historySyncGoogle = "Google"
    override val historySyncBoth = "Both"
    override val historySyncPromptTitle = "Sync your watch history?"
    override val historySyncPromptBody = "Choose where to record what you watch and listen to in VMTube so recommendations adapt to your tastes:"
    override val historySyncLocalDesc = "Kept on this device only to power local VMTube recommendations."
    override val historySyncGoogleDesc = "Reports playback to YouTube / YT Music so your Google recommendations adapt."
    override val historySyncBothDesc = "Syncs to both your Google account and local VMTube history (recommended)."
    override val historySyncPromptFooter = "You can change this anytime in Settings."
    override val homeEmptyTitle = "Unable to load feed"
    override val homeEmptyBody = "Check your internet connection and try again."
    override val retryBtn = "Retry"
    override val refreshBtn = "Refresh"

    override val searchHint = "Search or paste a link (video, playlist, mix)..."
    override val pasteLinkBtn = "Paste"
    override val clearBtn = "Clear"
    override val searchBtn = "Search"
    override val recentSearchesTitle = "Recent searches"
    override val detectedVideoChip = "Video link detected"
    override val detectedPlaylistChip = "Playlist link detected"
    override val detectedMixChip = "YouTube Mix link detected"
    override val openLinkDirectlyBtn = "Open directly"
    override val inspectDownloadBtn = "Download"
    override val searchEmptyTitle = "Search YouTube & YT Music"
    override val searchEmptySub = "Enter keywords or paste any video, playlist, or mix link."
    override val noResultsTitle = "No results found"
    override val searchFilterAll = "All"
    override val searchFilterSongs = "Songs"
    override val searchFilterVideos = "Videos"
    override val searchFilterPlaylists = "Playlists"
    override val searchFillSuggestionDesc = "Fill search query"
    override val loadingMoreLabel = "Loading more content…"
    override val badgeMusicSong = "Song"
    override val badgeMusicVideo = "Video"

    override val playlistMixBadge = "YouTube Mix"
    override val playlistBadge = "Playlist"
    override val localPlaylistBadge = "Local playlist"
    override val trackCountFormat: (Int) -> String = { count -> "$count item(s)" }
    override val playAllBtn = "Play all"
    override val shufflePlayBtn = "Shuffle"
    override val selectAllBtn = "Select all"
    override val deselectAllBtn = "Deselect all"
    override val downloadSelectedBtn: (Int) -> String = { n -> "Download ($n)" }
    override val renamePlaylistBtn = "Rename"
    override val deletePlaylistBtn = "Delete"

    override val libraryDownloadsTab = "Downloads"
    override val libraryQueueTab = "Queue"
    override val libraryHistoryTab = "History"
    override val libraryPlaylistsTab = "Playlists"
    override val downloadsEmptyTitle = "No downloads yet"
    override val downloadsEmptySub = "Download videos or tracks to play them offline in the built-in player."
    override val badgeAudioAndVideo = "Audio + Video"
    override val badgeVideoOnly = "Video"
    override val badgeAudioOnly = "Audio"
    override val playVideoBtn = "Play video"
    override val playAudioBtn = "Play audio"
    override val downloadMissingAudio = "+ Download Audio"
    override val downloadMissingVideo = "+ Download Video"
    override val deleteFilesBtn = "Delete"
    override val deleteConfirmTitle = "Delete this item?"
    override val deleteConfirmBody = "Downloaded files will be removed from your library and storage."
    override val deleteChoiceTitle = "What do you want to delete?"
    override val deleteOnlyVideoOption = "Video only"
    override val deleteOnlyVideoSub = "Keeps the offline audio"
    override val deleteOnlyAudioOption = "Audio only"
    override val deleteOnlyAudioSub = "Keeps the offline video"
    override val deleteBothOption = "Both video and audio"
    override val deleteBothSub = "Completely removes this item from downloads"
    override val deleteVideoBtn = "Delete video"
    override val deleteAudioBtn = "Delete audio"
    override val deleteBothBtn = "Delete both"
    override val deletedVideoOnlyToast = "Video deleted (audio kept)"
    override val deletedAudioOnlyToast = "Audio deleted (video kept)"
    override val deletedDownloadToast = "Download deleted"

    override val queueEmptyTitle = "Queue is empty"
    override val queueEmptySub = "Active and finished downloads will appear here."
    override val queueClearFinishedBtn = "Clear finished"
    override val statusQueued = "Queued"
    override val statusDownloading = "Downloading"
    override val statusProcessing = "Converting / Tagging"
    override val statusDone = "Done"
    override val statusError = "Error"
    override val statusCancelled = "Cancelled"
    override val cancelBtn = "Cancel"
    override val retryDownloadBtn = "Retry"

    override val historyLocalTab = "Local"
    override val historyGoogleTab = "Google Account"
    override val historyEmptyTitle = "History is empty"
    override val historyEmptySub = "Items you play in VMTube will be saved here."
    override val clearHistoryBtn = "Clear history"
    override val playlistsLocalHeader = "Local playlists"
    override val playlistsGoogleHeader = "Google / YouTube playlists"
    override val googleLibraryEmptyHint = "No synced playlists — tap Refresh or reconnect your account."
    override val likedVideosTitle = "Liked videos"
    override val watchLaterTitle = "Watch later"
    override val likedMusicTitle = "Liked songs"
    override val newPlaylistBtn = "New playlist"
    override val playlistNameHint = "Playlist name"
    override val createBtn = "Create"
    override val saveBtn = "Save"
    override val addToPlaylistTitle = "Add to playlist"
    override val addedToPlaylistMsg: (String) -> String = { name -> "Added to \"$name\"" }

    override val playerAudioMode = "Audio"
    override val playerVideoMode = "Video"
    override val playerOfflineBadge = "Offline"
    override val playerOnlineBadge = "Streaming"
    override val playerLoadingStream = "Extracting stream..."
    override val playerSearchingCounterpart = "Finding official clip / song..."
    override val playerSwitchingMode = "Switching Audio / Video..."
    override val playerNoDualOfflineHint = "Download the other version to switch offline"
    override val playerQualityBtn = "Quality"
    override val playerAudioTrackBtn = "Audio track"
    override val playerSpeedBtn = "Speed"
    override val playerQueueBtn = "Queue"
    override val playerDownloadBtn = "Download"
    override val playerSponsorSkippedMsg: (String) -> String = { cat -> "Skipped $cat segment" }
    override val playerUndoSkipBtn = "Undo skip"
    override val playerSelectQualityTitle = "Video quality"
    override val playerSelectAudioTrackTitle = "Audio track / language"
    override val playerSelectSpeedTitle = "Playback speed"
    override val playerUpNextTitle = "Up next"
    override val playerLyricsBtn = "Lyrics"
    override val lyricsLoading = "Finding lyrics..."
    override val lyricsUnavailable = "No lyrics found"
    override val lyricsRomajiToggle = "Romaji"
    override val lyricsSaveOffline = "Save offline"
    override val lyricsSavedOffline = "Offline lyrics"
    override val lyricsDeleteOffline = "Delete offline lyrics"
    override val lyricsDeleteConfirmTitle = "Delete offline lyrics?"
    override val lyricsDeleteConfirmBody = "Saved offline lyrics on this device for this track will be removed."
    override val lyricsSyncSyllable = "Syllable"
    override val lyricsSyncWord = "Word"
    override val lyricsSyncLine = "Synced"
    override val lyricsSyncPlain = "Plain"
    override val lyricsSelectSourceTitle = "Lyrics sources"
    override val lyricsSearchHint = "Search title or artist..."
    override val lyricsSearchingAll = "Searching lyrics databases..."
    override val lyricsNoCandidates = "No other versions found"
    override val lyricsChooseSourceBtn = "Choose source"
    override val likeBtn = "Like"
    override val dislikeBtn = "Dislike"
    override val likedAddedToast = "Added to Liked"
    override val likedRemovedToast = "Removed from Liked"
    override val dislikedToast = "Marked as Disliked"
    override val signInToRateToast = "Sign in with Google to rate"
    override val playlistTabLocal = "Local"
    override val playlistTabYouTube = "YouTube"
    override val playlistTabYtMusic = "YT Music"
    override val signInToUseRemotePlaylists = "Sign in with Google to access your YouTube and YT Music playlists."
    override val noRemotePlaylistsHint = "No writable playlists found on this account."
    override val playlistAddFailedToast = "Failed to add to playlist"
    override val playNextBtn = "Play next"
    override val addToQueueBtn = "Add to queue"
    override val addedToQueueNextToast = "Playing next"
    override val addedToQueueEndToast = "Added to queue"
    override val playlistAddedToQueueToast: (Int) -> String = { n -> "$n tracks added to queue" }
    override val shareLinkBtn = "Share link"
    override val swipeToQueueLabel = "Play next"
    override val pipBtnDesc = "Picture-in-Picture (PiP)"
    override val playerLockScreenDesc = "Lock screen"
    override val playerScreenLocked = "Screen locked"
    override val playerUnlockScreen = "Unlock"
    override val playerSpeed2xBadge = "2x"
    override val playerZoomFill = "Zoomed to fill"
    override val playerZoomFit = "Original fit"
    override val playerBrightnessLabel = "Brightness"
    override val playerVolumeLabel = "Volume"
    override val queueLockedLabel = "Locked"
    override val queueUnlockedLabel = "Unlocked"
    override val queueLockedHint = "Unlock to reorder or remove tracks"
    override val queueUnlockedHint = "Move or remove tracks in the queue"
    override val queueMoveUpDesc = "Move up"
    override val queueMoveDownDesc = "Move down"
    override val queueRemoveItemDesc = "Remove from queue"
    override val googleSessionExpiredHint = "Google session expired — sign in again in Settings."
    override val playerSubtitlesBtn = "Subtitles"
    override val subtitlesOff = "Off"
    override val subtitlesAutoSuffix = "(auto)"
    override val subtitlesNoneAvailable = "No subtitles available"

    override val downloadSheetTitle = "Download options"
    override val downloadSheetBatchTitle: (Int) -> String = { n -> "Batch download ($n items)" }
    override val downloadModeVideo = "Video"
    override val downloadModeAudio = "Audio"
    override val downloadModeBoth = "Both (Audio + Video)"
    override val videoSettingsHeader = "Video settings"
    override val audioSettingsHeader = "Audio settings"
    override val resolutionLabel = "Video resolution"
    override val containerLabel = "Container format"
    override val audioFormatLabel = "Audio format"
    override val audioBitrateLabel = "Audio quality / bitrate"
    override val losslessLabel = "Lossless"
    override val embedMetadataLabel = "Metadata (Title, Artist, Album, Year)"
    override val embedThumbnailLabel = "HD Thumbnail / Album Cover Art"
    override val embedSubsLabel = "Embed subtitles (FR/EN)"
    override val downloadLyricsLabel = "Download lyrics (offline)"
    override val audioTrackLanguageLabel = "Preferred audio language"
    override val audioTrackAuto = "Default / Auto"
    override val customFileNameLabel = "Custom filename (optional)"
    override val sponsorBlockCutDownloadLabel = "Cut SponsorBlock segments"
    override val downloadLocationLabel = "Save location"
    override val chooseFolderBtn = "Choose folder"
    override val dontAskLocationAgain = "Don't ask location again"
    override val dontAskFormatQualityAgain = "Don't ask format and quality again"
    override val startDownloadBtn = "Start download"
    override val startBothDownloadsBtn = "Download Audio + Video"
    override val downloadQueuedToast = "Added to download queue"

    override val settingsTitle = "Settings"
    override val settingsGoogleSection = "Google Account & Sync"
    override val googleSignedInAs: (String) -> String = { name -> "Signed in as $name" }
    override val googleLocalModeTitle = "Local mode active (signed out)"
    override val googleLocalModeDesc = "Sign in with Google to sync recommendations, history, and YouTube playlists without manual cookie files."
    override val googleSignInBtn = "Sign in with Google"
    override val googleSignOutBtn = "Sign out"
    override val googleSyncNowBtn = "Sync now"
    override val googleLoginTitle = "Google Sign-In"
    override val googleLoginHint = "Sign in to Google / YouTube, then wait a moment."
    override val googleLoginDoneBtn = "Done"

    override val settingsDownloadLocationSection = "Location, Format & Quality"
    override val currentFolderLabel = "Download folder"
    override val askLocationEveryTime = "Always ask location"
    override val askFormatQualityEveryTime = "Always ask format and quality"
    override val defaultDownloadPrefsTitle = "Default values (when prompts are disabled)"
    override val defaultDownloadModeLabel = "Default mode"

    override val settingsAppearanceSection = "Appearance & Language"
    override val languageLabel = "Interface language"
    override val languageFr = "Français"
    override val languageEn = "English"
    override val themeLabel = "Theme"
    override val themeSystem = "System"
    override val themeDark = "Dark"
    override val themeLight = "Light"
    override val colorThemeLabel = "Color theme"
    override val colorThemeHint = "Choose a vibrant color atmosphere for the entire app."
    override val colorThemeName: (AppColorTheme) -> String = { theme ->
        when (theme) {
            AppColorTheme.CRIMSON_PULSE -> "Crimson Pulse"
            AppColorTheme.AMETHYST_VIBE -> "Amethyst Vibe"
            AppColorTheme.OCEAN_NEON -> "Ocean Neon"
            AppColorTheme.EMERALD_GROOVE -> "Emerald Groove"
            AppColorTheme.SUNSET_AMBER -> "Sunset Amber"
            AppColorTheme.ROSE_VELVET -> "Rose Velvet"
            AppColorTheme.MIDNIGHT_MONO -> "Midnight Mono"
        }
    }
    override val swipeNextHint = "Next"
    override val swipePreviousHint = "Previous"
    override val dynamicColorLabel = "Material You dynamic colors"
    override val adaptiveThemeLabel = "Adaptive theme (Artwork / Thumbnail)"
    override val adaptiveThemeDesc = "Automatically adapts the app's colors to match the playing music cover art or video thumbnail."
    override val animatedPlayerBgLabel = "Animated player background"
    override val animatedPlayerBgDesc = "Shows a moving Apple Music-style multicolor gradient adapted to the current artwork or thumbnail in the expanded player."
    override val downloadProtectionTitle = "Download protection"
    override val downloadProtectionMusicLabel = "Music (Audio)"
    override val downloadProtectionVideoLabel = "Videos"
    override val downloadModeUnprotected = "Unprotected"
    override val downloadModeProtected = "Protected"
    override val protectedAudioDescOn = "Private VMTube storage: downloaded music stays hidden from external music apps."
    override val protectedAudioDescOff = "Public storage (Music/VMTube): downloaded music appears in external music apps."
    override val protectedVideoDescOn = "Private VMTube storage: downloaded videos stay hidden from Android Gallery / Albums."
    override val protectedVideoDescOff = "Public storage (Movies/VMTube): downloaded videos appear in Android Gallery / Albums."
    override val protectMusicDownloadCheck = "Protected mode (hide from external music apps)"
    override val protectVideoDownloadCheck = "Protected mode (hide from Gallery / Albums)"
    override val protectedStorageLocationLabel = "Protected private storage (VMTube only)"
    override val defaultPublicFoldersLabel = "Public folders (Music/VMTube & Movies/VMTube)"
    override val resetDefaultFolderBtn = "Default"
    override val badgeProtected = "Protected"

    override val settingsEngineSection = "Engine & Streaming Player"
    override val maxConcurrentDownloadsLabel = "Concurrent downloads"
    override val concurrentFragmentsLabel = "Concurrent fragments"
    override val concurrentFragmentsHint = "4 recommended to avoid HTTP 429 rate limits."
    override val previewVideoQualityLabel = "Default player video quality"
    override val previewAudioQualityLabel = "Default player audio quality"
    override val qualityBest = "Best available"
    override val qualityMedium = "Medium"
    override val qualityLow = "Data saver"
    override val preloadNextLabel = "Preload next video / track"
    override val preloadNextOff = "Off"
    override val preloadNextMinute = "1 min"
    override val preloadNextHint: (Int, Int) -> String = { preload, crossfade ->
        when {
            preload <= 0 && crossfade <= 0 ->
                "Off — the next item loads once playback finishes."
            preload <= 0 && crossfade > 0 ->
                "Automatically prepares just before the ${crossfade}s crossfade."
            preload > 0 && crossfade <= 0 ->
                "Automatically preloads the next video or track ${if (preload == 60) "1 min" else "${preload}s"} before the end."
            else ->
                "Preloads ${if (preload == 60) "1 min" else "${preload}s"} before end in video mode, and ${preload + crossfade}s before end in audio mode (${preload}s + ${crossfade}s crossfade)."
        }
    }
    override val crossfadeLabel = "Smooth transition (Crossfade)"
    override val crossfadeOff = "Off"
    override val crossfadeSecondsValue: (Int) -> String = { s -> "${s}s" }
    override val crossfadeHint = "Gradually fades out the current track while fading in the next one over the final seconds (Audio / Music mode)."

    override val settingsSponsorBlockSection = "SponsorBlock"
    override val sponsorBlockEnableLabel = "Enable SponsorBlock (player & downloads)"
    override val sponsorBlockSkipModeLabel = "Playback skip behavior"
    override val sponsorBlockSkipModeAuto = "Automatic"
    override val sponsorBlockSkipModePrompt = "Prompt (Skip button)"
    override val sponsorBlockSkipNowBtn: (String) -> String = { cat -> "Skip ($cat)" }
    override val sponsorBlockDismissPromptBtn = "Dismiss"
    override val sponsorBlockAccurateCutLabel = "Accurate cut when downloading (re-encode)"
    override val sponsorBlockCategoriesLabel = "Categories to skip / cut"

    override val settingsLyricsSection = "Lyrics & Musixmatch API"
    override val musixmatchApiKeyLabel = "Musixmatch API key (optional)"
    override val musixmatchApiKeyHint = "Paste your developer.musixmatch.com key"
    override val musixmatchApiKeyDesc = "Enables the official Musixmatch API (word-by-word RichSync, synced LRC & plain lyrics) alongside LyricsPlus, Kugou, NetEase, LRCLIB & YouTube Music."
    override val musixmatchApiKeySaved = "Musixmatch API key saved"

    override val settingsUpdatesSection = "App Updates"
    override val currentVersionLabel = "Installed version"
    override val autoCheckUpdatesLabel = "Check automatically on startup"
    override val updateSourceUrlLabel = "Update source"
    override val updateSourceUrlHint = "https://apt.izzysoft.de/fdroid/repo or GitHub/Codeberg URL"
    override val updateSourceSavedToast = "Update source saved"
    override val updateSourceDesc = "Supports IzzyOnDroid / F-Droid, Codeberg Releases, GitHub Releases (and GitHub Store / Obtainium), or custom JSON manifests."
    override val checkUpdatesNowBtn = "Check now"
    override val checkingUpdatesMsg = "Checking for updates..."
    override val appUpToDateMsg = "VMTube is up to date"
    override val updateAvailableTitle = "Update available"
    override val updateAvailableBanner: (String) -> String = { v -> "New version v$v available" }
    override val updateChangelogHeader = "What's new"
    override val updateNoChangelog = "No release notes provided."
    override val updateDownloadInstallBtn = "Download & install"
    override val updateInstallNowBtn = "Install now"
    override val updateDownloadingMsg = "Downloading APK..."
    override val updateVerifyingMsg = "Verifying integrity (SHA-256)..."
    override val updateLaterBtn = "Later"
    override val updateIgnoreVersionBtn = "Skip this version"
    override val updateOpenReleasePageBtn = "Release page"
    override val updateInstallPermissionHint = "Allow \"Install unknown apps\" for VMTube in Android settings, then tap Install now."

    override val settingsMaintenanceSection = "yt-dlp Engine, FFmpeg & Logs"
    override val ytdlpStatusLabel = "yt-dlp engine"
    override val ffmpegStatusLabel = "FFmpeg"
    override val statusReady = "Ready"
    override val statusInitializing = "Initializing..."
    override val statusUnavailable = "Unavailable"
    override val updateYtdlpBtn = "Update yt-dlp"
    override val updatingYtdlpMsg = "Updating yt-dlp..."
    override val viewLogsBtn = "View logs"

    override val logsTitle = "Logs & Diagnostics"
    override val logsAppTab = "Application"
    override val logsCrashTab = "Crashes"
    override val logsEmpty = "No entries in this log."
    override val copyBtn = "Copy"
    override val copiedToast = "Copied to clipboard"

    override val queueAutoplayLabel = "Autoplay"
    override val queueAutoplayHint = "Automatically appends similar songs & videos"
    override val queueUserAddedBadge = "Queued"
    override val queueAutoAddedBadge = "Auto"
    override val queueLoadingAutoplay = "Finding similar tracks…"
    override val playerSuggestionsBtn = "Suggestions"
    override val suggestionsTitle = "Suggestions"
    override val suggestionsUpNextHeader = "Up next"
    override val suggestionsForYouHeader = "Related & suggested"
    override val suggestionsEmpty = "No suggestions available right now."
    override val suggestionsLoading = "Loading suggestions…"
    override val suggestionsRefreshDesc = "Refresh suggestions"
    override val settingsAutoplayLabel = "Auto-queue similar items (Autoplay)"
    override val settingsAutoplayDesc = "Automatically queues related music or videos using your recommendation algorithm"

    override val statusPaused = "Paused"
    override val queuePauseDownloadsBtn = "Pause"
    override val queueResumeDownloadsBtn = "Resume"
    override val queueDownloadsPausedBanner = "Download queue paused"
    override val downloadAlreadyDownloadedToast = "Already downloaded"
    override val downloadAllAlreadyDownloadedToast = "All items are already downloaded"
    override val downloadAlreadyQueuedToast = "Already in download queue"
    override val downloadAddedWhilePausedToast = "Added to queue (paused)"
    override val downloadQueuedSkippedFormat: (Int, Int) -> String = { added, skipped ->
        "$added queued • $skipped already downloaded skipped"
    }

    override val saveCommunityPlaylistBtn = "Save playlist"
    override val savePlaylistTitle = "Save playlist"
    override val importToNewLocalPlaylistBtn = "Import as new local playlist"
    override val importToNewLocalPlaylistDesc = "Copies all tracks into a new offline VMTube playlist"
    override val savePlaylistToGoogleLibraryBtn = "Save to my library"
    override val savePlaylistToGoogleLibraryDesc = "Saves this community playlist directly to your YouTube / YT Music library"
    override val copyPlaylistToNewRemoteBtn = "Copy into new playlist"
    override val playlistSavedToLibraryToast = "Playlist saved to your library"
    override val playlistImportedTracksToast: (Int, String) -> String = { count, title ->
        "Added $count track(s) to \"$title\""
    }
    override val createPlaylistDestinationLabel = "Destination"
    override val playlistCreatedToast: (String) -> String = { title ->
        "Playlist \"$title\" created"
    }
    override val playlistCreateFailedToast = "Could not create playlist"

    override val allowMobileDataDownloadsLabel = "Download over mobile data"
    override val allowMobileDataDownloadsDesc = "Off by default to save cellular data (waits automatically for Wi-Fi)"
    override val downloadWaitingWifiBanner = "Waiting for Wi-Fi (mobile data downloads are disabled)"
    override val downloadWaitingWifiToast = "Queued • Waiting for Wi-Fi connection"
    override val downloadWaitingWifiStatus = "Waiting for Wi-Fi"

    override val privateBrowsingLabel = "Private browsing"
    override val privateBrowsingDesc = "Browse and play without saving watch history, searches, or affecting recommendations"
    override val privateBrowsingBannerTitle = "Private browsing active"
    override val privateBrowsingBannerSubtitle = "Watch history, searches & personalized recommendations paused"
    override val privateBrowsingExitBtn = "Turn off"
    override val privateBrowsingEnabledToast = "Private browsing enabled"
    override val privateBrowsingDisabledToast = "Private browsing turned off"

    override val settingsDiscordSection = "Discord Rich Presence (OAuth2)"
    override val discordConnectBtn = "Connect with Discord"
    override val discordDisconnectBtn = "Disconnect"
    override val discordConnectedAs: (String) -> String = { name -> "Connected as $name" }
    override val discordConnectingMsg = "Connecting to Discord…"
    override val discordNotConnectedDesc = "Share what you watch or listen to live on your Discord profile (VMTube logo, title, creator/album, pause state)."
    override val discordRpcEnableLabel = "Enable Discord RPC display"
    override val discordRpcInPrivateLabel = "Enable RPC in Private browsing"
    override val discordRpcInPrivateDesc = "Keep updating your Discord status even while Private browsing is turned on"
    override val discordStatusActive = "Discord status active"
    override val discordStatusIdle = "Idle in VMTube"
    override val discordStatusHiddenPrivate = "Hidden (Private browsing)"
    override val discordStatusDisabled = "RPC disabled"
    override val discordLoginSuccessToast: (String) -> String = { name ->
        "Discord connected: $name"
    }
    override val discordLoginFailedToast = "Discord OAuth2 sign-in failed"

    override val playerShareBtn = "Share"
    override val shareSheetTitle = "Share link"
    override val copyLinkBtn = "Copy link"
    override val shareOtherAppsBtn = "Share to other apps"
    override val linkCopiedToast = "Link copied to clipboard"
    override val defaultLinksTitle = "Open YouTube / YT Music links"
    override val defaultLinksDesc = "Allow VMTube to open YouTube, YouTube Music, and youtu.be links from other apps."
    override val defaultLinksBtn = "Configure \"Open by default\""

    override val playerChangeVideoBtn = "Change video"
    override val playerChangeAudioBtn = "Change audio"
    override val counterpartPickerTitle = "Linked Audio / Video version"
    override val counterpartAudioTab = "Linked audio"
    override val counterpartVideoTab = "Linked video"
    override val counterpartSearchHint = "Search a track, clip or paste a link..."
    override val counterpartSearchingMsg = "Searching matches…"
    override val counterpartNoResults = "No results found. Try another query or paste a YouTube link."
    override val counterpartStatusManual = "Manual link active"
    override val counterpartStatusAuto = "Automatic matching"
    override val counterpartResetAutoBtn = "Reset (Auto)"
    override val counterpartCurrentBadge = "Current"
    override val counterpartVideoUpdatedToast = "Linked video updated"
    override val counterpartAudioUpdatedToast = "Linked audio updated"
    override val counterpartResetToast = "Link reset to automatic"

    override val castBtnDesc = "Cast to TV"
    override val castSheetTitle = "Cast to Android TV"
    override val castSearchingDevices = "Scanning Wi-Fi for VMTube TV receivers…"
    override val castNoDevicesFound = "No TV receivers found automatically on this network."
    override val castManualIpHint = "TV IP address (e.g. 192.168.1.42)"
    override val castConnectBtn = "Connect"
    override val castDisconnectBtn = "Disconnect"
    override val castConnectingLabel = "Connecting…"
    override fun castActiveOnDevice(deviceName: String) = "Casting to $deviceName"
    override val castVolumeLabel = "TV Volume"
    override val castShowLyricsOnTvLabel = "Lyrics on TV"
    override val castRescanBtn = "Rescan"
    override val castManageBtn = "Manage"
    override val castSyncSubtitleHint = "Audio, video, subtitles, and crossfade synced with phone."

    override val castTvInstallSection = "Android TV App (VMTube Cast)"
    override val castTvInstallHelpToggle = "How to install VMTube Cast on TV?"
    override val castTvInstallSubtitle = "Install the VMTube Cast companion app on Android TV, Google TV, or Fire TV to cast music, videos, lyrics, and smooth crossfades."
    override val castTvDownloaderCodeLabel = "Downloader Code (AFTVnews)"
    override val castTvCopyCodeBtn = "Copy"
    override val castTvCopyApkLinkBtn = "Copy APK link"
    override val castTvDownloadApkBtn = "Download APK"
    override val castTvCodeCopiedToast = "Downloader code 3565918 copied"
    override val castTvLinkCopiedToast = "VMTube Cast APK link copied"
    override val castTvInstallStep1 = "1. Install \"Downloader by AFTVnews\" from the Play Store on your TV."
    override val castTvInstallStep2 = "2. Open Downloader and enter code 3565918 (or the direct APK URL)."
    override val castTvInstallStep3 = "3. Allow \"Unknown sources\" for Downloader and install VMTube Cast."
    override val castTvInstallStep4 = "4. Open VMTube Cast on the same Wi-Fi as your phone, then tap the Cast icon."
    override val castTvAutoUpdateNote = "Future VMTube Cast updates can then be installed directly from the TV app menu."

    override val settingsSearchHint = "Search settings..."
    override val settingsSearchEmpty = "No matching settings"
    override val settingsCatAppearanceTitle = "Appearance"
    override val settingsCatAppearanceSubtitle = "Language, theme, colors, adaptive theme, animated background"
    override val settingsCatPlayerTitle = "Player"
    override val settingsCatPlayerSubtitle = "Quality, autoplay, preload, crossfade, SponsorBlock, lyrics"
    override val settingsCatDownloadsTitle = "Downloads & storage"
    override val settingsCatDownloadsSubtitle = "Folders, protected mode, default formats, speed"
    override val settingsCatAccountsTitle = "Accounts & privacy"
    override val settingsCatAccountsSubtitle = "Google account, history sync, private browsing, Discord RPC"
    override val settingsCatCastTvTitle = "Cast & TV"
    override val settingsCatCastTvSubtitle = "Install VMTube Cast on Android TV / Google TV"
    override val settingsCatSystemTitle = "Updates & system"
    override val settingsCatSystemSubtitle = "App & yt-dlp updates, logs, default links"
    override val settingsPlayerPlaybackSection = "Playback & Transitions"
    override val settingsDownloadSpeedSection = "Download Speed & Engine"
    override val settingsUpdateBadge = "Update"
    override val resumeAtLabel: (String) -> String = { time -> "Resume at $time" }

    override val backgroundContentLoadingNotif = "Loading content in background…"
    override val backgroundPlaylistLoadingNotif = "Loading playlist tracks…"
    override val backgroundLoadingTitle = "Background activity"
    override val backgroundLoadingUnrestricted = "Unrestricted"
    override val backgroundLoadingOptimized = "Optimized (may pause loading)"
    override val backgroundLoadingDesc = "Allow VMTube to run without battery restrictions so Android / OEM power savers don't stop playback, preloading, or playlists when you leave the app."
    override val backgroundLoadingAllowBtn = "Allow in background"
    override val backgroundLoadingSettingsBtn = "Battery settings"

    override val settingsVMTubeAccountSection = "VMTube Account (Cloud Sync)"
    override val vmtubeAccountSubtitleDisconnected = "Sync your history, playlists, watch progress, and preferences across devices (Phone, TV, PC)."
    override val vmtubeAccountSignedInAs: (String) -> String = { email -> "Signed in: $email" }
    override val vmtubeAccountLastSyncLabel: (String) -> String = { value -> "Last sync: $value" }
    override val vmtubeAccountNeverSynced = "Not synced yet"
    override val vmtubeAccountEmailLabel = "Email address"
    override val vmtubeAccountPasswordLabel = "Password (min. 6 characters)"
    override val vmtubeAccountSignInBtn = "Sign in"
    override val vmtubeAccountSignUpBtn = "Create account"
    override val vmtubeAccountSignOutBtn = "Sign out"
    override val vmtubeAccountSyncNowBtn = "Sync now"
    override val vmtubeAccountSyncingLabel = "Syncing…"
    override val vmtubeAccountLinkTvBtn = "Connect a TV"
    override val vmtubeAccountSessionSyncLabel = "Cross-device playback handoff"
    override val vmtubeAccountSessionSyncDesc = "Shares the active track and queue between your phone, TV, and PC."
    override val vmtubeAccountResumeCloudSessionBtn = "Load cloud session"
    override val vmtubeAccountLocalOnlyNote = "Google cookies, Discord tokens, Musixmatch API key, and downloads always stay strictly on this device."
    override val vmtubeAccountEmailConfirmSent = "Account created! Check your email to confirm your address, then sign in."
    override val vmtubeAccountSyncSuccessToast = "VMTube sync complete"
    override val vmtubeTvApproveDialogTitle = "Connect a TV device"
    override val vmtubeTvApproveDialogDesc = "Enter the 6-character code displayed on your TV or Fire TV to authorize access to your VMTube account."
    override val vmtubeTvApproveCodeLabel = "TV code (6 characters)"
    override val vmtubeTvApproveConfirmBtn = "Authorize device"
    override val vmtubeTvApproveSuccessToast: (String) -> String = { device -> "$device connected to VMTube account" }
    override val vmtubeTvApproveNeedSignInMsg = "Sign in to your VMTube account in Settings > Accounts first to authorize a TV."

    override val storageInternalLabel = "Internal storage (Downloads)"
    override val storageRemovableLabel = "External / USB storage"
    override val storageChooseVolumeLabel = "Download storage volume"
    override val storageFreeSpaceFormat: (String) -> String = { space -> "$space free" }
    override val tvRemoteConnectedBadge: (Int) -> String = { n -> "Mobile remote ($n)" }
    override val tvNowPlayingBtn = "Now playing"
    override val tvPrivateModeShort = "Private"
    override val tvQrScanHint = "Scan this QR code or enter this code on your phone in VMTube > Settings > Accounts > Connect a TV:"
    override val tvCodeExpireIn: (String) -> String = { t -> "Expires in $t" }
    override val tvRegenerateCodeBtn = "New code"
    override val tvEmailLoginSection = "Or classic sign in (email & password)"
    override val tvWebViewTitleGoogle = "Google / YouTube Sign-In (TV)"
    override val tvWebViewTitleDiscord = "Discord Sign-In (TV)"
    override val tvWebViewCursorHint = "D-pad = cursor • OK = click • Back = previous page"
    override val tvWebViewBackBtn = "Close"
    override val tvWebViewDoneBtn = "Done"
    override val tvRemoteControlSection = "Remote control from VMTube mobile"
    override val tvRemoteControlEnableLabel = "Allow Cast-style remote control"
    override val tvRemoteControlDesc: (String) -> String = { addr -> "Auto LAN discovery + manual IP: $addr" }
    override val tvSpeedBtn: (String) -> String = { s -> "Speed $s" }
    override val tvSubtitlesToggleBtn = "Subtitles"
    override val tvSubtitlesOffLabel = "Off"
    override val tvLyricsToggleBtn = "Lyrics"
    override val tvLyricsProviderBtn = "Lyrics provider"
    override val tvChangeVideoBtn = "Change video"
    override val tvChangeAudioBtn = "Change audio"
    override val tvSwitchToVideoBtn = "Switch to Video"
    override val tvSwitchToAudioBtn = "Switch to Audio"
    override val tvSettingsGearBtn = "Settings"
    override val tvQueueAndUpNextSection = "Queue & Up next"
    override val tvRecommendationsSection = "Recommendations"
    override val tvLongPressHint = "Long-press OK or Menu button for options"
    override val tvPlayerControlsHint = "OK / D-pad for controls • Down for queue and suggestions"
    override val tvBackBtn = "Back"
    override val tvPlayNowBtn = "Play now"
    override val tvPlayBtn = "Play"
    override val tvPauseBtn = "Pause"
    override val tvNextBtn = "Next"
    override val tvPrevBtn = "Previous"
    override val tvShuffleBtn = "Shuffle"
    override val tvRepeatBtn = "Repeat"
    override val tvPairWithPhoneQrBtn = "Sign in with phone (QR)"
    override val tvManualWebViewLoginBtn = "Manual sign-in (WebView)"
    override val tvPairOverlayTitle = "Sign in with your phone"
    override val tvPairOverlayHint = "Scan this QR code with your phone (same Wi-Fi) to transfer Google and/or Discord from VMTube Mobile."
    override val tvPairPinLabel = "Manual PIN"
    override val tvPairAddressLabel = "TV address"
    override val tvPairLocalOnlySecurityNote = "Direct transfer over your local Wi-Fi only (never stored on any server)."
    override val tvPairSuccessToast = "Account(s) connected from phone"
    override val tvPairNoLanError = "No local Wi-Fi/Ethernet address detected on TV."
    override val mobileSendAccountsToTvBtn = "Send Google / Discord to a TV"
    override val mobileTvTransferDialogTitle = "Transfer to VMTube TV"
    override val mobileTvTransferHostLabel = "TV IP address (e.g. 192.168.1.42)"
    override val mobileTvTransferPinLabel = "PIN shown on TV"
    override val mobileTvTransferSelectLabel = "Accounts to transfer:"
    override val mobileTvTransferNotSignedInHint = "Not signed in on this phone"
    override val mobileTvTransferConfirmBtn = "Send to TV"
    override val mobileTvTransferSuccessToast = "Account(s) transferred to TV"
    override val mobileTvTransferNothingSelectedError = "Select at least one connected account."

    override fun sponsorCategoryLabel(category: SponsorBlockCategory): String = when (category) {
        SponsorBlockCategory.SPONSOR -> "Sponsor"
        SponsorBlockCategory.INTRO -> "Intro"
        SponsorBlockCategory.OUTRO -> "Outro"
        SponsorBlockCategory.SELFPROMO -> "Self-promo"
        SponsorBlockCategory.INTERACTION -> "Interaction reminder"
        SponsorBlockCategory.MUSIC_OFFTOPIC -> "Non-music section"
    }
}

fun stringsForLanguage(languageCode: String): AppStrings =
    if (languageCode.equals("en", ignoreCase = true)) EnStrings else FrStrings

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { FrStrings }
