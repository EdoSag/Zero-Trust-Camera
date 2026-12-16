import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_dotenv/flutter_dotenv.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:zero_trust_core/zero_trust_core.dart';

import 'app/account_gate.dart';
import 'app/camera_bridge.dart';
import 'app/camera_config.dart';
import 'l10n/l10n.dart';
import 'private_vault/vault_page.dart';
import 'ui/home_page.dart';

/// The Flutter half of ZT Camera: the Private vault, and account, language,
/// appearance and about.
/// The camera itself (viewfinder, shutter, gallery, camera settings) is
/// native Android code in `android/capture`, and is what the launcher opens;
/// these screens open from its settings.
///
/// The core's start (ztRunApp): the language picked in Settings, the
/// account server, then the links in account emails (ZtEmailLinks), before
/// the first screen. The Offline build has no account: no server, so no
/// email links to wait for.
Future<void> main() => ztRunApp(
  config: cameraAppConfig,
  beforeStart: () async {
    await dotenv.load(fileName: '.env');
    // The camera screens started from GrapheneOS Camera (MIT): its notice
    // is listed under Open source licences.
    LicenseRegistry.addLicense(() async* {
      yield LicenseEntryWithLineBreaks(const [
        'Camera screens (from GrapheneOS Camera)',
      ], await rootBundle.loadString('assets/licenses/capture-upstream.txt'));
    });
  },
  server: const bool.fromEnvironment('ZT_OFFLINE')
      ? null
      : () => ZtServer.fromEnv(dotenv.env),
  app: const ZeroTrustCameraApp(),
);

class ZeroTrustCameraApp extends ConsumerStatefulWidget {
  const ZeroTrustCameraApp({super.key, this.home = const HomePage()});

  final Widget home;

  @override
  ConsumerState<ZeroTrustCameraApp> createState() => _ZeroTrustCameraAppState();
}

class _ZeroTrustCameraAppState extends ConsumerState<ZeroTrustCameraApp>
    with WidgetsBindingObserver {
  final _navigator = GlobalKey<NavigatorState>();
  bool _resetWaiting = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    WidgetsBinding.instance.addPostFrameCallback((_) {
      // A reset-password link that finished signing in before this screen
      // listened.
      _openAccountToReset();
      // The camera's gallery button opens these screens on the Private
      // vault.
      _showRequestedScreen();
    });
    // The camera screens follow the language picked here: now, and (in
    // build) every time it changes.
    ref
        .read(cameraBridgeProvider)
        .setLanguage(ref.read(ztLanguageProvider)?.languageCode);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) _showRequestedScreen();
  }

  Future<void> _showRequestedScreen() async {
    final screen = await ref.read(cameraBridgeProvider).takeScreen();
    if (screen != 'vault') return;
    final nav = _navigator.currentState;
    if (nav == null) return;
    var onVault = false;
    nav.popUntil((Route<dynamic> r) {
      onVault = r.settings.name == PrivateVaultPage.routeName;
      return onVault || r.isFirst;
    });
    if (!onVault) {
      unawaited(nav.push(PrivateVaultPage.route(fromCamera: true)));
    }
  }

  /// The account page on top of the first page, to choose a new password,
  /// while a reset link's recovery sign-in waits.
  void _openAccountToReset() {
    if (!mounted || !ref.read(ztPasswordRecoveryProvider)) return;
    final nav = _navigator.currentState;
    if (nav == null) {
      // No navigator yet: the first frames wait for the strings to load.
      if (_resetWaiting) return;
      _resetWaiting = true;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        _resetWaiting = false;
        _openAccountToReset();
      });
      return;
    }
    nav
      ..popUntil((Route<dynamic> r) => r.isFirst)
      ..push(AccountGate.route());
  }

  @override
  Widget build(BuildContext context) {
    ref.listen<Locale?>(ztLanguageProvider, (_, Locale? next) {
      ref.read(cameraBridgeProvider).setLanguage(next?.languageCode);
    });
    // A reset-password email link opens this app on its first page, not on
    // the account page. Listening from the start (not only once the account
    // page is open) is what catches the link, and the account page is then
    // opened to show "choose a new password".
    ref.listen<bool>(ztPasswordRecoveryProvider, (_, bool recovering) {
      if (recovering) _openAccountToReset();
    });
    return ZtAppFrame(
      // On-device task switcher label; the store name is Zero-Trust Camera.
      title: 'ZT Camera',
      // The Private vault is pushed from outside the widget tree (the
      // camera's gallery button, on resume), and the account page by a
      // reset link.
      navigatorKey: _navigator,
      localizationsDelegates: const [AppL10n.delegate],
      home: widget.home,
    );
  }
}
