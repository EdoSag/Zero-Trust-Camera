import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:zero_trust_core/testing.dart';
import 'package:zero_trust_core/zero_trust_core.dart';
import 'package:zerotrust_camera/app/camera_bridge.dart';
import 'package:zerotrust_camera/app/camera_config.dart';
import 'package:zerotrust_camera/main.dart';
import 'package:zerotrust_camera/ui/home_page.dart';

import 'support/app.dart';

/// An account server that is never reached, whose session events the test
/// raises itself (what a reset link raises once its code is accepted).
class _Server extends FakeAccountBackend implements AccountSessionEvents {
  final events = StreamController<AccountSessionEvent>.broadcast();

  @override
  Stream<AccountSessionEvent> get sessionEvents => events.stream;
}

/// The app as it starts, signed out of [server].
Widget _camera(_Server server, {CameraBridge? bridge}) => ProviderScope(
  overrides: [
    ztAppConfigProvider.overrideWithValue(cameraAppConfig),
    ztPreferencesStoreProvider.overrideWithValue(InMemoryPreferencesStore()),
    cameraBridgeProvider.overrideWithValue(bridge ?? FakeBridge()),
    accountServiceProvider.overrideWithValue(
      AccountService(server, params: fastKdf),
    ),
  ],
  child: const ZeroTrustCameraApp(),
);

void main() {
  tearDown(ZtEmailLinks.debugReset);

  testWidgets(
    'the camera screens are told the language, at start and on change',
    (tester) async {
      final fake = FakeBridge();
      final server = _Server();
      addTearDown(server.events.close);
      await tester.pumpWidget(_camera(server, bridge: fake));
      await tester.pumpAndSettle();
      expect(fake.languages, ['en']);

      final container = ProviderScope.containerOf(
        tester.element(find.byType(HomePage)),
      );
      await container.read(ztLanguageProvider.notifier).set(ZtLanguages.hebrew);
      await tester.pumpAndSettle();
      expect(fake.languages, ['en', 'he']);
      expect(
        Directionality.of(tester.element(find.byType(HomePage))),
        TextDirection.rtl,
      );

      // "Phone language": the camera follows the phone again.
      await container.read(ztLanguageProvider.notifier).set(null);
      await tester.pumpAndSettle();
      expect(fake.languages, ['en', 'he', null]);
    },
  );

  testWidgets(
    'a reset-password link opens "choose a new password" from the first page',
    (tester) async {
      final server = _Server();
      addTearDown(server.events.close);
      await tester.pumpWidget(_camera(server));
      await tester.pumpAndSettle();
      // The account page has not been opened: nothing but the first page.
      expect(find.byType(HomePage), findsOneWidget);
      expect(find.byType(ZtResetPasswordScreen), findsNothing);

      // What the link raises once its code is accepted.
      server.events.add(AccountSessionEvent.passwordRecovery);
      await tester.pumpAndSettle();
      expect(find.byType(ZtResetPasswordScreen), findsOneWidget);
    },
  );

  testWidgets(
    'a reset link accepted before the first screen still opens the reset',
    (tester) async {
      // The link that started the app signed in for recovery before any
      // screen listened to the session events.
      await ZtEmailLinks.listen(
        source: _NoLinks(),
        verifyRecovery: (_) async {},
        onWeb: false,
      );
      await ZtEmailLinks.handle(
        'https://zerotrust.bz/auth/camera/#token_hash=abc&type=recovery',
      );
      expect(ZtEmailLinks.recoveryPending, isTrue);

      final server = _Server();
      addTearDown(server.events.close);
      await tester.pumpWidget(_camera(server));
      await tester.pumpAndSettle();
      expect(find.byType(ZtResetPasswordScreen), findsOneWidget);
    },
  );

  test('the password-reset link still comes back to this app', () {
    expect(
      ZtEmailLinks.passwordResetFor('camera'),
      'https://zerotrust.bz/auth/camera/',
    );
    expect(ZtEmailLinks.confirmed, 'https://zerotrust.bz/auth/confirmed/');
  });
}

/// No link opened the app, and none arrives.
class _NoLinks implements ZtLinkSource {
  @override
  Future<String?> initialLink() async => null;

  @override
  Stream<String> get links => const Stream.empty();
}
