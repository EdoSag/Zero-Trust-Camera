import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:zero_trust_core/testing.dart';
import 'package:zero_trust_core/zero_trust_core.dart';
import 'package:zerotrust_camera/app/camera_bridge.dart';
import 'package:zerotrust_camera/app/camera_config.dart';
import 'package:zerotrust_camera/l10n/l10n.dart';

/// Records what would be sent to the camera screens.
class FakeBridge extends CameraBridge {
  final List<String?> languages = [];
  int closed = 0;
  int docScanner = 0;
  int proCamera = 0;
  int panorama = 0;
  int defaultApps = 0;

  @override
  Future<void> setLanguage(String? languageCode) async =>
      languages.add(languageCode);

  @override
  Future<void> close() async => closed++;

  @override
  Future<void> openDocScanner() async => docScanner++;

  @override
  Future<void> openProCamera() async => proCamera++;

  @override
  Future<void> openPanorama() async => panorama++;

  @override
  Future<void> openDefaultApps() async => defaultApps++;
}

late FakeBridge bridge;

/// [home] inside the app's real theme and languages, signed out of an
/// account server that is never reached, and nothing native behind it.
Widget app(
  Widget home, {
  Locale locale = ZtLanguages.english,
  List<Override> overrides = const [],
}) {
  bridge = FakeBridge();
  return ProviderScope(
    overrides: [
      ztAppConfigProvider.overrideWithValue(cameraAppConfig),
      ztPreferencesStoreProvider.overrideWithValue(InMemoryPreferencesStore()),
      cameraBridgeProvider.overrideWithValue(bridge),
      accountServiceProvider.overrideWithValue(
        AccountService(FakeAccountBackend(), params: fastKdf),
      ),
      ...overrides,
    ],
    child: Consumer(
      builder: (context, ref, _) => MaterialApp(
        // The suite's real theme: its full-width buttons break rows that a
        // plain theme lets through.
        theme: ZtTheme.light(accent: cameraAppConfig.accent),
        locale: locale,
        supportedLocales: ZtLanguages.supported,
        localizationsDelegates: const [
          AppL10n.delegate,
          ...ZtLanguages.delegates,
        ],
        home: home,
      ),
    ),
  );
}
