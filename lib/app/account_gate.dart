import 'package:flutter/material.dart';
import 'package:zero_trust_core/zero_trust_core.dart';

/// The Zero-Trust account, for those who want one: the camera works without
/// it. A page of its own, opened from the first page: the core's gate in its
/// "account on its own page" mode, with the shared settings behind it.
///
/// Signed out: sign in or create an account. Signed in but locked (cold
/// start, auto-lock): unlock with the account password. A new recovery key
/// is always shown, and confirmed, before the vault opens. The sign-in and
/// unlock screens have a close button back to the first page, and a lock
/// doesn't close this page: it shows the unlock screen.
class AccountGate extends StatelessWidget {
  const AccountGate({super.key});

  static Route<void> route() =>
      MaterialPageRoute<void>(builder: (_) => const AccountGate());

  @override
  Widget build(BuildContext context) {
    // Back to the page this was opened from.
    void leave() =>
        Navigator.of(context).popUntil((Route<dynamic> r) => r.isFirst);

    return ZtAccountGate(
      // The account is optional and only for backup: no "use without an
      // account" here, the camera already works without one.
      allowLocal: false,
      emailRedirectTo: ZtEmailLinks.confirmed,
      passwordResetRedirectTo: ZtEmailLinks.passwordResetFor('camera'),
      onClose: leave,
      popOnLock: false,
      // Signed in and unlocked: the settings every Zero-Trust app shows
      // (password, recovery key, auto-lock, language, delete account...).
      home: (_) => ZtSettingsPage(
        onSignedOut: leave,
        privacyPolicyUrl: Uri.parse('https://zerotrust.bz/privacy'),
        termsUrl: Uri.parse('https://zerotrust.bz/terms'),
        supportUrl: Uri.parse('https://zerotrust.bz/support'),
      ),
    );
  }
}
