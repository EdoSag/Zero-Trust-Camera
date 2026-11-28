import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:intl/intl.dart' as intl;

import 'app_l10n_en.dart';
import 'app_l10n_he.dart';

// ignore_for_file: type=lint

/// Callers can lookup localized strings with an instance of AppL10n
/// returned by `AppL10n.of(context)`.
///
/// Applications need to include `AppL10n.delegate()` in their app's
/// `localizationDelegates` list, and the locales they support in the app's
/// `supportedLocales` list. For example:
///
/// ```dart
/// import 'generated/app_l10n.dart';
///
/// return MaterialApp(
///   localizationsDelegates: AppL10n.localizationsDelegates,
///   supportedLocales: AppL10n.supportedLocales,
///   home: MyApplicationHome(),
/// );
/// ```
///
/// ## Update pubspec.yaml
///
/// Please make sure to update your pubspec.yaml to include the following
/// packages:
///
/// ```yaml
/// dependencies:
///   # Internationalization support.
///   flutter_localizations:
///     sdk: flutter
///   intl: any # Use the pinned version from flutter_localizations
///
///   # Rest of dependencies
/// ```
///
/// ## iOS Applications
///
/// iOS applications define key application metadata, including supported
/// locales, in an Info.plist file that is built into the application bundle.
/// To configure the locales supported by your app, you’ll need to edit this
/// file.
///
/// First, open your project’s ios/Runner.xcworkspace Xcode workspace file.
/// Then, in the Project Navigator, open the Info.plist file under the Runner
/// project’s Runner folder.
///
/// Next, select the Information Property List item, select Add Item from the
/// Editor menu, then select Localizations from the pop-up menu.
///
/// Select and expand the newly-created Localizations item then, for each
/// locale your application supports, add a new item and select the locale
/// you wish to add from the pop-up menu in the Value field. This list should
/// be consistent with the languages listed in the AppL10n.supportedLocales
/// property.
abstract class AppL10n {
  AppL10n(String locale)
    : localeName = intl.Intl.canonicalizedLocale(locale.toString());

  final String localeName;

  static AppL10n of(BuildContext context) {
    return Localizations.of<AppL10n>(context, AppL10n)!;
  }

  static const LocalizationsDelegate<AppL10n> delegate = _AppL10nDelegate();

  /// A list of this localizations delegate along with the default localizations
  /// delegates.
  ///
  /// Returns a list of localizations delegates containing this delegate along with
  /// GlobalMaterialLocalizations.delegate, GlobalCupertinoLocalizations.delegate,
  /// and GlobalWidgetsLocalizations.delegate.
  ///
  /// Additional delegates can be added by appending to this list in
  /// MaterialApp. This list does not have to be used at all if a custom list
  /// of delegates is preferred or required.
  static const List<LocalizationsDelegate<dynamic>> localizationsDelegates =
      <LocalizationsDelegate<dynamic>>[
        delegate,
        GlobalMaterialLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
      ];

  /// A list of this localizations delegate's supported locales.
  static const List<Locale> supportedLocales = <Locale>[
    Locale('en'),
    Locale('he'),
  ];

  /// No description provided for @homeTitle.
  ///
  /// In en, this message translates to:
  /// **'ZT Camera'**
  String get homeTitle;

  /// No description provided for @homeTagline.
  ///
  /// In en, this message translates to:
  /// **'Photos and videos are saved without location, date or phone details.'**
  String get homeTagline;

  /// No description provided for @backToCamera.
  ///
  /// In en, this message translates to:
  /// **'Back to camera'**
  String get backToCamera;

  /// No description provided for @accountSignIn.
  ///
  /// In en, this message translates to:
  /// **'Sign in or create an account'**
  String get accountSignIn;

  /// No description provided for @accountOptional.
  ///
  /// In en, this message translates to:
  /// **'Optional: the camera and the Private vault work without one. An account is needed only for the encrypted backup of the vault.'**
  String get accountOptional;

  /// No description provided for @accountManage.
  ///
  /// In en, this message translates to:
  /// **'Password, security and sign out'**
  String get accountManage;

  /// No description provided for @privacySection.
  ///
  /// In en, this message translates to:
  /// **'What your photos keep'**
  String get privacySection;

  /// No description provided for @privacyLocation.
  ///
  /// In en, this message translates to:
  /// **'Location'**
  String get privacyLocation;

  /// No description provided for @privacyLocationNever.
  ///
  /// In en, this message translates to:
  /// **'Never saved in a photo or video. Only inside the Private vault, and only if you turn it on there.'**
  String get privacyLocationNever;

  /// No description provided for @privacyDateTime.
  ///
  /// In en, this message translates to:
  /// **'Date and time'**
  String get privacyDateTime;

  /// No description provided for @privacyModel.
  ///
  /// In en, this message translates to:
  /// **'Phone make and model'**
  String get privacyModel;

  /// No description provided for @privacyOffByDefault.
  ///
  /// In en, this message translates to:
  /// **'Not saved, unless you turn it on in the camera\'s settings'**
  String get privacyOffByDefault;

  /// No description provided for @privacyOtherApps.
  ///
  /// In en, this message translates to:
  /// **'Photos taken for other apps'**
  String get privacyOtherApps;

  /// No description provided for @privacyOtherAppsNever.
  ///
  /// In en, this message translates to:
  /// **'Always saved with nothing extra'**
  String get privacyOtherAppsNever;

  /// No description provided for @cameraScreensLicence.
  ///
  /// In en, this message translates to:
  /// **'The camera screens started from GrapheneOS Camera (MIT licence). ZT Camera is not made or endorsed by GrapheneOS.'**
  String get cameraScreensLicence;

  /// No description provided for @homeVault.
  ///
  /// In en, this message translates to:
  /// **'Private vault'**
  String get homeVault;

  /// No description provided for @homeVaultSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Encrypted photos and videos, only in this app'**
  String get homeVaultSubtitle;

  /// No description provided for @vaultTitle.
  ///
  /// In en, this message translates to:
  /// **'Private vault'**
  String get vaultTitle;

  /// No description provided for @vaultLocked.
  ///
  /// In en, this message translates to:
  /// **'The vault is locked'**
  String get vaultLocked;

  /// No description provided for @vaultLockedBody.
  ///
  /// In en, this message translates to:
  /// **'Photos and videos here are encrypted. Open them with your fingerprint, face or screen lock.'**
  String get vaultLockedBody;

  /// No description provided for @vaultUnlock.
  ///
  /// In en, this message translates to:
  /// **'Unlock'**
  String get vaultUnlock;

  /// No description provided for @vaultLock.
  ///
  /// In en, this message translates to:
  /// **'Lock'**
  String get vaultLock;

  /// No description provided for @vaultSetUpTitle.
  ///
  /// In en, this message translates to:
  /// **'Keep photos in a Private vault'**
  String get vaultSetUpTitle;

  /// No description provided for @vaultSetUpBody.
  ///
  /// In en, this message translates to:
  /// **'New photos and videos are encrypted on this phone and open only here, after your fingerprint, face or screen lock. The gallery and other apps never see them. No account is needed.\n\nIf you remove your phone\'s screen lock, the vault can\'t be opened again.'**
  String get vaultSetUpBody;

  /// No description provided for @vaultSetUp.
  ///
  /// In en, this message translates to:
  /// **'Set up the vault'**
  String get vaultSetUp;

  /// No description provided for @vaultNeedsScreenLock.
  ///
  /// In en, this message translates to:
  /// **'Set a screen lock on your phone first. The vault opens with it.'**
  String get vaultNeedsScreenLock;

  /// No description provided for @vaultKeyLost.
  ///
  /// In en, this message translates to:
  /// **'The vault\'s key is gone because the phone\'s screen lock was removed, so its photos can\'t be opened.'**
  String get vaultKeyLost;

  /// No description provided for @vaultFailed.
  ///
  /// In en, this message translates to:
  /// **'That didn\'t work. Try again.'**
  String get vaultFailed;

  /// No description provided for @vaultAll.
  ///
  /// In en, this message translates to:
  /// **'All'**
  String get vaultAll;

  /// No description provided for @vaultFavourites.
  ///
  /// In en, this message translates to:
  /// **'Favourites'**
  String get vaultFavourites;

  /// No description provided for @vaultAlbums.
  ///
  /// In en, this message translates to:
  /// **'Albums'**
  String get vaultAlbums;

  /// No description provided for @vaultTrash.
  ///
  /// In en, this message translates to:
  /// **'Trash'**
  String get vaultTrash;

  /// No description provided for @vaultEmpty.
  ///
  /// In en, this message translates to:
  /// **'Nothing here yet. Photos and videos you take in Private mode, and ones you import, show up here.'**
  String get vaultEmpty;

  /// No description provided for @vaultTrashEmpty.
  ///
  /// In en, this message translates to:
  /// **'The trash is empty'**
  String get vaultTrashEmpty;

  /// No description provided for @vaultTrashNote.
  ///
  /// In en, this message translates to:
  /// **'Items in the trash are deleted for good after 30 days.'**
  String get vaultTrashNote;

  /// No description provided for @vaultImport.
  ///
  /// In en, this message translates to:
  /// **'Import from gallery'**
  String get vaultImport;

  /// No description provided for @vaultImported.
  ///
  /// In en, this message translates to:
  /// **'Added {count}. The originals are still in your gallery: delete them there if you want them gone.'**
  String vaultImported(int count);

  /// No description provided for @vaultPrivateMode.
  ///
  /// In en, this message translates to:
  /// **'Private mode for new photos'**
  String get vaultPrivateMode;

  /// No description provided for @vaultPrivateModeOn.
  ///
  /// In en, this message translates to:
  /// **'New photos and videos go here'**
  String get vaultPrivateModeOn;

  /// No description provided for @vaultPrivateModeOff.
  ///
  /// In en, this message translates to:
  /// **'New photos and videos go to the gallery'**
  String get vaultPrivateModeOff;

  /// No description provided for @vaultFavourite.
  ///
  /// In en, this message translates to:
  /// **'Favourite'**
  String get vaultFavourite;

  /// No description provided for @vaultAddToAlbum.
  ///
  /// In en, this message translates to:
  /// **'Add to album'**
  String get vaultAddToAlbum;

  /// No description provided for @vaultNewAlbum.
  ///
  /// In en, this message translates to:
  /// **'New album'**
  String get vaultNewAlbum;

  /// No description provided for @vaultAlbumName.
  ///
  /// In en, this message translates to:
  /// **'Album name'**
  String get vaultAlbumName;

  /// No description provided for @vaultCreate.
  ///
  /// In en, this message translates to:
  /// **'Create'**
  String get vaultCreate;

  /// No description provided for @vaultCancel.
  ///
  /// In en, this message translates to:
  /// **'Cancel'**
  String get vaultCancel;

  /// No description provided for @vaultDelete.
  ///
  /// In en, this message translates to:
  /// **'Delete'**
  String get vaultDelete;

  /// No description provided for @vaultSaveToGallery.
  ///
  /// In en, this message translates to:
  /// **'Save to gallery'**
  String get vaultSaveToGallery;

  /// No description provided for @vaultSaved.
  ///
  /// In en, this message translates to:
  /// **'Saved {count} to the gallery, without location, date or phone details'**
  String vaultSaved(int count);

  /// No description provided for @vaultShare.
  ///
  /// In en, this message translates to:
  /// **'Share without details'**
  String get vaultShare;

  /// No description provided for @vaultMoveToTrash.
  ///
  /// In en, this message translates to:
  /// **'Move to trash'**
  String get vaultMoveToTrash;

  /// No description provided for @vaultRestore.
  ///
  /// In en, this message translates to:
  /// **'Restore'**
  String get vaultRestore;

  /// No description provided for @vaultDeleteForever.
  ///
  /// In en, this message translates to:
  /// **'Delete for good'**
  String get vaultDeleteForever;

  /// No description provided for @vaultDeleteForeverConfirm.
  ///
  /// In en, this message translates to:
  /// **'Delete {count, plural, =1{this item} other{{count} items}} for good? This can\'t be undone.'**
  String vaultDeleteForeverConfirm(int count);

  /// No description provided for @vaultSelected.
  ///
  /// In en, this message translates to:
  /// **'{count} selected'**
  String vaultSelected(int count);

  /// No description provided for @vaultRemoveFromAlbum.
  ///
  /// In en, this message translates to:
  /// **'Remove from album'**
  String get vaultRemoveFromAlbum;

  /// No description provided for @vaultDeleteAlbum.
  ///
  /// In en, this message translates to:
  /// **'Delete album'**
  String get vaultDeleteAlbum;

  /// No description provided for @vaultAlbumCount.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 item} other{{count} items}}'**
  String vaultAlbumCount(int count);

  /// No description provided for @vaultNoAlbums.
  ///
  /// In en, this message translates to:
  /// **'No albums yet'**
  String get vaultNoAlbums;

  /// No description provided for @vaultPlay.
  ///
  /// In en, this message translates to:
  /// **'Play'**
  String get vaultPlay;

  /// No description provided for @scanHistoryTitle.
  ///
  /// In en, this message translates to:
  /// **'Scan history'**
  String get scanHistoryTitle;

  /// No description provided for @scanHistoryKeep.
  ///
  /// In en, this message translates to:
  /// **'Keep scan history'**
  String get scanHistoryKeep;

  /// No description provided for @scanHistoryKeepHint.
  ///
  /// In en, this message translates to:
  /// **'Codes you scan are kept here, in the Private vault, where only you can open them.'**
  String get scanHistoryKeepHint;

  /// No description provided for @scanHistoryEmpty.
  ///
  /// In en, this message translates to:
  /// **'No scans kept yet.'**
  String get scanHistoryEmpty;

  /// No description provided for @scanHistoryDelete.
  ///
  /// In en, this message translates to:
  /// **'Delete'**
  String get scanHistoryDelete;

  /// No description provided for @scanHistoryClear.
  ///
  /// In en, this message translates to:
  /// **'Clear all'**
  String get scanHistoryClear;

  /// No description provided for @scanHistoryClearTitle.
  ///
  /// In en, this message translates to:
  /// **'Clear scan history?'**
  String get scanHistoryClearTitle;

  /// No description provided for @scanHistoryClearMessage.
  ///
  /// In en, this message translates to:
  /// **'{count, plural, =1{1 scan will be deleted.} other{{count} scans will be deleted.}}'**
  String scanHistoryClearMessage(int count);

  /// No description provided for @scanHistoryCopied.
  ///
  /// In en, this message translates to:
  /// **'Copied'**
  String get scanHistoryCopied;

  /// No description provided for @homeScanDocument.
  ///
  /// In en, this message translates to:
  /// **'Scan a document'**
  String get homeScanDocument;

  /// No description provided for @homeScanDocumentSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Straight, clean pages as a PDF, with the text read on your phone'**
  String get homeScanDocumentSubtitle;

  /// No description provided for @homePanorama.
  ///
  /// In en, this message translates to:
  /// **'Panorama (beta)'**
  String get homePanorama;

  /// No description provided for @homePanoramaSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Turn slowly and the phone joins the view into one wide photo'**
  String get homePanoramaSubtitle;

  /// No description provided for @homeProCamera.
  ///
  /// In en, this message translates to:
  /// **'Pro camera'**
  String get homeProCamera;

  /// No description provided for @homeProCameraSubtitle.
  ///
  /// In en, this message translates to:
  /// **'ISO, shutter speed, focus and white balance by hand, and RAW photos'**
  String get homeProCameraSubtitle;

  /// No description provided for @vaultCopyText.
  ///
  /// In en, this message translates to:
  /// **'Copy text'**
  String get vaultCopyText;

  /// No description provided for @vaultEdit.
  ///
  /// In en, this message translates to:
  /// **'Edit a copy'**
  String get vaultEdit;

  /// No description provided for @vaultNoText.
  ///
  /// In en, this message translates to:
  /// **'No text found in this photo'**
  String get vaultNoText;

  /// No description provided for @vaultTextTitle.
  ///
  /// In en, this message translates to:
  /// **'Text'**
  String get vaultTextTitle;

  /// No description provided for @vaultCopy.
  ///
  /// In en, this message translates to:
  /// **'Copy'**
  String get vaultCopy;

  /// No description provided for @vaultBackup.
  ///
  /// In en, this message translates to:
  /// **'Encrypted backup'**
  String get vaultBackup;

  /// No description provided for @backupTitle.
  ///
  /// In en, this message translates to:
  /// **'Encrypted backup'**
  String get backupTitle;

  /// No description provided for @backupIntro.
  ///
  /// In en, this message translates to:
  /// **'Each photo is encrypted on this phone with its own key before it goes to your Zero Trust account. The server can\'t see it. Restore it on a new phone with your account.'**
  String get backupIntro;

  /// No description provided for @backupSignIn.
  ///
  /// In en, this message translates to:
  /// **'Sign in to your Zero Trust account on the home screen to back up the vault.'**
  String get backupSignIn;

  /// No description provided for @backupOn.
  ///
  /// In en, this message translates to:
  /// **'Back up the vault'**
  String get backupOn;

  /// No description provided for @backupCount.
  ///
  /// In en, this message translates to:
  /// **'{done} of {total} backed up'**
  String backupCount(int done, int total);

  /// No description provided for @backupEverything.
  ///
  /// In en, this message translates to:
  /// **'Everything in the vault'**
  String get backupEverything;

  /// No description provided for @backupAlbums.
  ///
  /// In en, this message translates to:
  /// **'Only these albums'**
  String get backupAlbums;

  /// No description provided for @backupVideos.
  ///
  /// In en, this message translates to:
  /// **'Videos too'**
  String get backupVideos;

  /// No description provided for @backupVideosSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Videos take a lot of storage. Each up to 2 GB; longer ones stay on this phone only.'**
  String get backupVideosSubtitle;

  /// No description provided for @backupNow.
  ///
  /// In en, this message translates to:
  /// **'Back up now'**
  String get backupNow;

  /// No description provided for @backupRestore.
  ///
  /// In en, this message translates to:
  /// **'Restore to this phone'**
  String get backupRestore;

  /// No description provided for @backupRestoreSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Brings back photos from your account that aren\'t on this phone'**
  String get backupRestoreSubtitle;

  /// No description provided for @backupDone.
  ///
  /// In en, this message translates to:
  /// **'{count} backed up'**
  String backupDone(int count);

  /// No description provided for @backupRestored.
  ///
  /// In en, this message translates to:
  /// **'{count} restored'**
  String backupRestored(int count);

  /// No description provided for @backupTooLarge.
  ///
  /// In en, this message translates to:
  /// **'{count} too large, kept on this phone only'**
  String backupTooLarge(int count);

  /// No description provided for @backupFailed.
  ///
  /// In en, this message translates to:
  /// **'{count} didn\'t go through. They\'ll be tried again next time.'**
  String backupFailed(int count);

  /// No description provided for @backupFull.
  ///
  /// In en, this message translates to:
  /// **'Your account\'s storage is full. The rest will wait.'**
  String get backupFull;

  /// No description provided for @backupProgress.
  ///
  /// In en, this message translates to:
  /// **'{done} of {total}'**
  String backupProgress(int done, int total);

  /// No description provided for @backupWifiOnly.
  ///
  /// In en, this message translates to:
  /// **'Wi-Fi only'**
  String get backupWifiOnly;

  /// No description provided for @backupWifiOnlySubtitle.
  ///
  /// In en, this message translates to:
  /// **'The automatic backup waits for Wi-Fi and doesn\'t use mobile data'**
  String get backupWifiOnlySubtitle;

  /// No description provided for @backupChargingOnly.
  ///
  /// In en, this message translates to:
  /// **'Only while charging'**
  String get backupChargingOnly;

  /// No description provided for @backupChargingOnlySubtitle.
  ///
  /// In en, this message translates to:
  /// **'The automatic backup waits until the phone is on the charger'**
  String get backupChargingOnlySubtitle;

  /// No description provided for @backupNowSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Runs right away, on any network'**
  String get backupNowSubtitle;

  /// No description provided for @vaultSearch.
  ///
  /// In en, this message translates to:
  /// **'Search'**
  String get vaultSearch;

  /// No description provided for @vaultSearchClose.
  ///
  /// In en, this message translates to:
  /// **'Close search'**
  String get vaultSearchClose;

  /// No description provided for @vaultSearchHint.
  ///
  /// In en, this message translates to:
  /// **'Album, date, what is in it, or text'**
  String get vaultSearchHint;

  /// No description provided for @vaultSearchDates.
  ///
  /// In en, this message translates to:
  /// **'Pick dates'**
  String get vaultSearchDates;

  /// No description provided for @vaultSearchEmpty.
  ///
  /// In en, this message translates to:
  /// **'Nothing in the vault matches'**
  String get vaultSearchEmpty;

  /// No description provided for @protectTitle.
  ///
  /// In en, this message translates to:
  /// **'How your photos are protected'**
  String get protectTitle;

  /// No description provided for @protectSubtitle.
  ///
  /// In en, this message translates to:
  /// **'What is encrypted, what leaves the phone, and what the app can\'t protect'**
  String get protectSubtitle;

  /// No description provided for @protectGalleryTitle.
  ///
  /// In en, this message translates to:
  /// **'Photos in the gallery'**
  String get protectGalleryTitle;

  /// No description provided for @protectGalleryBody.
  ///
  /// In en, this message translates to:
  /// **'Saved with only what a picture needs: size, rotation and colour. No location, date, phone model or hidden thumbnail, unless you turn date or model on in the camera\'s settings. They are ordinary files: any app you allow to see your photos can open them.'**
  String get protectGalleryBody;

  /// No description provided for @protectVaultTitle.
  ///
  /// In en, this message translates to:
  /// **'The Private vault'**
  String get protectVaultTitle;

  /// No description provided for @protectVaultBody.
  ///
  /// In en, this message translates to:
  /// **'Each photo is encrypted in memory, with its own key, before it reaches storage. That key is sealed to this phone\'s vault key, which opens only after your fingerprint, face or screen lock. From the lock screen the camera can add to the vault but can\'t open it. If you turn on location for the vault, the place is kept in the item\'s encrypted details, never in the picture.'**
  String get protectVaultBody;

  /// No description provided for @protectVideoTitle.
  ///
  /// In en, this message translates to:
  /// **'Private videos'**
  String get protectVideoTitle;

  /// No description provided for @protectVideoBody.
  ///
  /// In en, this message translates to:
  /// **'A video is recorded to a file only this app can reach, encrypted when you stop, and the file is then overwritten and deleted. Until you stop it is protected by Android\'s storage encryption, not by the vault. \"Record Private videos in memory\" in the camera\'s settings keeps the recording off storage; clips are then limited by the phone\'s memory.'**
  String get protectVideoBody;

  /// No description provided for @protectBackupTitle.
  ///
  /// In en, this message translates to:
  /// **'Encrypted backup'**
  String get protectBackupTitle;

  /// No description provided for @protectBackupBody.
  ///
  /// In en, this message translates to:
  /// **'Off until you turn it on. Each file is encrypted on this phone with its own key before it goes to your Zero Trust account. The server sees sizes and times, never pictures or album names. Whoever can sign in to your account and unlock it can restore them, so keep its password safe.'**
  String get protectBackupBody;

  /// No description provided for @protectNetworkTitle.
  ///
  /// In en, this message translates to:
  /// **'Network'**
  String get protectNetworkTitle;

  /// No description provided for @protectNetworkBody.
  ///
  /// In en, this message translates to:
  /// **'The camera screens have no network code. The app goes online only for your account and the backup, and only if you use them.'**
  String get protectNetworkBody;

  /// No description provided for @protectPermissionsTitle.
  ///
  /// In en, this message translates to:
  /// **'Permissions'**
  String get protectPermissionsTitle;

  /// No description provided for @protectPermissionsBody.
  ///
  /// In en, this message translates to:
  /// **'Camera. Microphone, for video only. Notifications, for backup progress and save errors. Network state, to tell Wi-Fi from mobile data for the backup. Location, asked for only if you turn on location for the Private vault. No access to your files.'**
  String get protectPermissionsBody;

  /// No description provided for @protectLimitsTitle.
  ///
  /// In en, this message translates to:
  /// **'What it can\'t protect'**
  String get protectLimitsTitle;

  /// No description provided for @protectLimitsBody.
  ///
  /// In en, this message translates to:
  /// **'A phone that is unlocked with the vault open. Photos you save or share out of the vault: they leave as ordinary files, without location, date or phone details. A phone whose screen lock someone else knows.'**
  String get protectLimitsBody;

  /// No description provided for @defaultCameraTitle.
  ///
  /// In en, this message translates to:
  /// **'Use as your camera'**
  String get defaultCameraTitle;

  /// No description provided for @defaultCameraSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Open ZT Camera from the power button and the lock screen'**
  String get defaultCameraSubtitle;

  /// No description provided for @defaultCameraIntro.
  ///
  /// In en, this message translates to:
  /// **'Android has no single switch for the default camera, so it takes two steps.'**
  String get defaultCameraIntro;

  /// No description provided for @defaultCameraStep1.
  ///
  /// In en, this message translates to:
  /// **'Double-press the power button, or open the camera from the lock screen. If Android asks which camera to use, pick ZT Camera and tap Always.'**
  String get defaultCameraStep1;

  /// No description provided for @defaultCameraStep2.
  ///
  /// In en, this message translates to:
  /// **'If another camera opens without asking, open that camera\'s App info, tap Open by default, clear its defaults, and try step 1 again.'**
  String get defaultCameraStep2;

  /// No description provided for @defaultCameraOpenSettings.
  ///
  /// In en, this message translates to:
  /// **'Open default apps'**
  String get defaultCameraOpenSettings;

  /// No description provided for @defaultCameraOtherApps.
  ///
  /// In en, this message translates to:
  /// **'Inside other apps, for example a chat app\'s camera button, Android 11 and later always use the camera that came with the phone. No app can change that.'**
  String get defaultCameraOtherApps;

  /// No description provided for @defaultCameraCardTitle.
  ///
  /// In en, this message translates to:
  /// **'Make ZT Camera your camera?'**
  String get defaultCameraCardTitle;

  /// No description provided for @defaultCameraCardBody.
  ///
  /// In en, this message translates to:
  /// **'Open it from the power button and the lock screen instead of the phone\'s own camera.'**
  String get defaultCameraCardBody;

  /// No description provided for @defaultCameraShowMe.
  ///
  /// In en, this message translates to:
  /// **'Show me how'**
  String get defaultCameraShowMe;

  /// No description provided for @defaultCameraNotNow.
  ///
  /// In en, this message translates to:
  /// **'Not now'**
  String get defaultCameraNotNow;

  /// No description provided for @vaultMore.
  ///
  /// In en, this message translates to:
  /// **'More'**
  String get vaultMore;

  /// No description provided for @vaultQuickHide.
  ///
  /// In en, this message translates to:
  /// **'Lock when face down'**
  String get vaultQuickHide;

  /// No description provided for @vaultQuickHideOn.
  ///
  /// In en, this message translates to:
  /// **'The vault now locks when you put the phone face down'**
  String get vaultQuickHideOn;

  /// No description provided for @vaultLocation.
  ///
  /// In en, this message translates to:
  /// **'Add location to vault photos'**
  String get vaultLocation;

  /// No description provided for @vaultLocationOn.
  ///
  /// In en, this message translates to:
  /// **'New Private vault photos keep their place, inside the vault only. Saved and shared copies never carry it.'**
  String get vaultLocationOn;

  /// No description provided for @vaultDisappearTitle.
  ///
  /// In en, this message translates to:
  /// **'Disappearing photos'**
  String get vaultDisappearTitle;

  /// No description provided for @vaultDisappearBody.
  ///
  /// In en, this message translates to:
  /// **'New photos and videos in the vault delete themselves for good after this time. They skip the trash and are never backed up. Items you already have stay as they are.'**
  String get vaultDisappearBody;

  /// No description provided for @vaultDisappearOff.
  ///
  /// In en, this message translates to:
  /// **'Off'**
  String get vaultDisappearOff;

  /// No description provided for @vaultDisappearHour.
  ///
  /// In en, this message translates to:
  /// **'After 1 hour'**
  String get vaultDisappearHour;

  /// No description provided for @vaultDisappearDay.
  ///
  /// In en, this message translates to:
  /// **'After 1 day'**
  String get vaultDisappearDay;

  /// No description provided for @vaultDisappearWeek.
  ///
  /// In en, this message translates to:
  /// **'After 1 week'**
  String get vaultDisappearWeek;

  /// No description provided for @vaultDisappearMonth.
  ///
  /// In en, this message translates to:
  /// **'After 30 days'**
  String get vaultDisappearMonth;

  /// No description provided for @vaultDisappearOn.
  ///
  /// In en, this message translates to:
  /// **'New vault photos and videos will now delete themselves. A timer marks them.'**
  String get vaultDisappearOn;

  /// No description provided for @vaultDisappearAfter.
  ///
  /// In en, this message translates to:
  /// **'Disappear after…'**
  String get vaultDisappearAfter;

  /// No description provided for @vaultDisappearKeep.
  ///
  /// In en, this message translates to:
  /// **'Keep (stop the timer)'**
  String get vaultDisappearKeep;

  /// No description provided for @vaultDisappearBadge.
  ///
  /// In en, this message translates to:
  /// **'Disappears'**
  String get vaultDisappearBadge;

  /// No description provided for @vaultContentSearch.
  ///
  /// In en, this message translates to:
  /// **'Search by what is in photos'**
  String get vaultContentSearch;

  /// No description provided for @vaultContentSearchOn.
  ///
  /// In en, this message translates to:
  /// **'The vault now looks at each photo on this phone, while it is open, so you can search for a dog, the beach or text in it. Nothing is uploaded.'**
  String get vaultContentSearchOn;

  /// No description provided for @vaultContentSearchOff.
  ///
  /// In en, this message translates to:
  /// **'Search by what is in photos is off, and what was worked out is forgotten.'**
  String get vaultContentSearchOff;

  /// No description provided for @vaultPinTitle.
  ///
  /// In en, this message translates to:
  /// **'Vault PIN and decoy vault'**
  String get vaultPinTitle;

  /// No description provided for @vaultPinBody.
  ///
  /// In en, this message translates to:
  /// **'After your fingerprint, face or screen lock, the vault asks for a PIN. Your main PIN opens this vault. A second, decoy PIN opens a separate vault that looks the same, for when someone makes you open it: put a few harmless photos there. Backup is not offered in the decoy vault.'**
  String get vaultPinBody;

  /// No description provided for @vaultPinMain.
  ///
  /// In en, this message translates to:
  /// **'Main PIN'**
  String get vaultPinMain;

  /// No description provided for @vaultPinDecoy.
  ///
  /// In en, this message translates to:
  /// **'Decoy PIN'**
  String get vaultPinDecoy;

  /// No description provided for @vaultPinRules.
  ///
  /// In en, this message translates to:
  /// **'4 to 12 digits each, and the two must be different'**
  String get vaultPinRules;

  /// No description provided for @vaultPinSave.
  ///
  /// In en, this message translates to:
  /// **'Save'**
  String get vaultPinSave;

  /// No description provided for @vaultPinOn.
  ///
  /// In en, this message translates to:
  /// **'The vault now asks for a PIN'**
  String get vaultPinOn;

  /// No description provided for @vaultPinEnter.
  ///
  /// In en, this message translates to:
  /// **'Enter your PIN'**
  String get vaultPinEnter;

  /// No description provided for @vaultPinOpen.
  ///
  /// In en, this message translates to:
  /// **'Open'**
  String get vaultPinOpen;

  /// No description provided for @vaultPinWrong.
  ///
  /// In en, this message translates to:
  /// **'Wrong PIN'**
  String get vaultPinWrong;

  /// No description provided for @vaultPinExpired.
  ///
  /// In en, this message translates to:
  /// **'Too many wrong PINs. Open the vault again.'**
  String get vaultPinExpired;

  /// No description provided for @vaultPinAskMain.
  ///
  /// In en, this message translates to:
  /// **'Enter your main PIN'**
  String get vaultPinAskMain;

  /// No description provided for @vaultPinChange.
  ///
  /// In en, this message translates to:
  /// **'Change PINs'**
  String get vaultPinChange;

  /// No description provided for @vaultPinTurnOff.
  ///
  /// In en, this message translates to:
  /// **'Turn off'**
  String get vaultPinTurnOff;

  /// No description provided for @vaultPinTurnOffConfirm.
  ///
  /// In en, this message translates to:
  /// **'Turn off the vault PIN? The decoy vault and everything in it are deleted for good.'**
  String get vaultPinTurnOffConfirm;

  /// No description provided for @vaultPinOff.
  ///
  /// In en, this message translates to:
  /// **'The vault PIN is off'**
  String get vaultPinOff;

  /// No description provided for @vaultPinReopen.
  ///
  /// In en, this message translates to:
  /// **'Lock the vault and open it with this PIN to change the settings.'**
  String get vaultPinReopen;

  /// No description provided for @vaultAppIcon.
  ///
  /// In en, this message translates to:
  /// **'App icon'**
  String get vaultAppIcon;

  /// No description provided for @vaultAppIconBody.
  ///
  /// In en, this message translates to:
  /// **'A plain icon and name on the home screen instead of ZT Camera\'s. The app opens as usual. Some home screens take a moment to update, and icons you placed yourself may need adding again.'**
  String get vaultAppIconBody;

  /// No description provided for @vaultAppIconStandard.
  ///
  /// In en, this message translates to:
  /// **'ZT Camera'**
  String get vaultAppIconStandard;

  /// No description provided for @vaultAppIconCalculator.
  ///
  /// In en, this message translates to:
  /// **'Calculator'**
  String get vaultAppIconCalculator;

  /// No description provided for @vaultAppIconNotes.
  ///
  /// In en, this message translates to:
  /// **'Notes'**
  String get vaultAppIconNotes;

  /// No description provided for @vaultAppIconChanged.
  ///
  /// In en, this message translates to:
  /// **'App icon changed'**
  String get vaultAppIconChanged;

  /// No description provided for @backupSpaceSaver.
  ///
  /// In en, this message translates to:
  /// **'Space saver'**
  String get backupSpaceSaver;

  /// No description provided for @backupSpaceSaverSubtitle.
  ///
  /// In en, this message translates to:
  /// **'Photos go up as smaller copies. The originals stay on this phone, but a restore brings back the smaller copies. Videos and RAW photos are not changed.'**
  String get backupSpaceSaverSubtitle;

  /// No description provided for @accountMediaTitle.
  ///
  /// In en, this message translates to:
  /// **'In your account'**
  String get accountMediaTitle;

  /// No description provided for @accountMediaIntro.
  ///
  /// In en, this message translates to:
  /// **'Backed up from another phone and not on this one. Tap one to open it from your account, or keep it on this phone.'**
  String get accountMediaIntro;

  /// No description provided for @accountMediaEmpty.
  ///
  /// In en, this message translates to:
  /// **'Everything in your account is already on this phone.'**
  String get accountMediaEmpty;

  /// No description provided for @accountMediaFailed.
  ///
  /// In en, this message translates to:
  /// **'Couldn\'t reach your account. Check the connection and try again.'**
  String get accountMediaFailed;

  /// No description provided for @accountMediaKeep.
  ///
  /// In en, this message translates to:
  /// **'Keep on this phone'**
  String get accountMediaKeep;

  /// No description provided for @accountMediaKept.
  ///
  /// In en, this message translates to:
  /// **'Saved to the vault on this phone'**
  String get accountMediaKept;

  /// No description provided for @accountMediaBusy.
  ///
  /// In en, this message translates to:
  /// **'A backup or restore is running. Try again when it ends.'**
  String get accountMediaBusy;

  /// No description provided for @accountMediaVideoNote.
  ///
  /// In en, this message translates to:
  /// **'Keep this video on this phone to play it.'**
  String get accountMediaVideoNote;

  /// No description provided for @accountMediaRawNote.
  ///
  /// In en, this message translates to:
  /// **'Keep this RAW photo on this phone to open it.'**
  String get accountMediaRawNote;

  /// No description provided for @offlineBuildTitle.
  ///
  /// In en, this message translates to:
  /// **'Offline build'**
  String get offlineBuildTitle;

  /// No description provided for @offlineBuildBody.
  ///
  /// In en, this message translates to:
  /// **'This build has no internet permission, so there is no account and no backup. Everything stays on this phone.'**
  String get offlineBuildBody;

  /// No description provided for @protectNetworkOffline.
  ///
  /// In en, this message translates to:
  /// **'This is the Offline build: the app has no internet permission at all. Nothing can leave the phone through it.'**
  String get protectNetworkOffline;
}

class _AppL10nDelegate extends LocalizationsDelegate<AppL10n> {
  const _AppL10nDelegate();

  @override
  Future<AppL10n> load(Locale locale) {
    return SynchronousFuture<AppL10n>(lookupAppL10n(locale));
  }

  @override
  bool isSupported(Locale locale) =>
      <String>['en', 'he'].contains(locale.languageCode);

  @override
  bool shouldReload(_AppL10nDelegate old) => false;
}

AppL10n lookupAppL10n(Locale locale) {
  // Lookup logic when only language code is specified.
  switch (locale.languageCode) {
    case 'en':
      return AppL10nEn();
    case 'he':
      return AppL10nHe();
  }

  throw FlutterError(
    'AppL10n.delegate failed to load unsupported locale "$locale". This is likely '
    'an issue with the localizations generation tool. Please file an issue '
    'on GitHub with a reproducible sample app and the gen-l10n configuration '
    'that was used.',
  );
}
