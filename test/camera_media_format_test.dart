import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:zero_trust_core/zero_trust_core.dart';
import 'package:zerotrust_camera/private_vault/vault_backup.dart';
import 'package:zt_suite_items/zt_suite_items.dart' as suite;

/// ZT Gallery reads Camera's backed-up vault items with the suite's reader
/// (zt_suite_items), with Camera's keys. What Camera writes must keep
/// reading there, field by field, and the other way round.
void main() {
  // Kept as milliseconds and read back in the phone's time zone.
  final takenAt = DateTime(2026, 12, 16, 9, 30);
  ZtAttachmentRef ref(String id, int size) => ZtAttachmentRef(
    id: id,
    key: Uint8List.fromList(List<int>.generate(32, (i) => i)),
    size: size,
  );

  test('the same kinds and format version as the suite reader', () {
    expect(cameraMediaCollection.kind, suite.cameraMediaCollection.kind);
    expect(cameraMediaCollection.kind, 'camera_media');
    expect(cameraMediaCollection.version, suite.cameraMediaCollection.version);
    expect(cameraAlbumCollection.kind, suite.cameraAlbumCollection.kind);
    expect(cameraAlbumCollection.kind, 'camera_album');
    expect(cameraAlbumCollection.version, suite.cameraAlbumCollection.version);
  });

  test('a video in parts, with every field, reads the same there', () {
    final written = CameraMedia(
      id: 'm1',
      type: 'video',
      mime: 'video/mp4',
      takenAt: takenAt,
      size: 30,
      file: ref('p1', 10),
      parts: [ref('p1', 10), ref('p2', 10), ref('p3', 10)],
      favourite: true,
      albums: const ['al1', 'al2'],
      lat: 32.0853,
      lon: 34.7818,
      saver: true,
      thumb: ref('t1', 2),
    );
    final json = cameraMediaCollection.encode(written);
    expect(suite.cameraMediaCollection.owns(json), isTrue);

    final read = suite.CameraMedia.fromJson('m1', json, takenAt);
    expect(read.id, 'm1');
    expect(read.isVideo, isTrue);
    expect(read.mime, 'video/mp4');
    expect(read.takenAt, written.takenAt);
    expect(read.size, 30);
    expect(read.file.id, 'p1');
    expect([for (final p in read.files) p.id], ['p1', 'p2', 'p3']);
    expect(read.files.first.key, written.file.key);
    expect(read.favourite, isTrue);
    expect(read.albums, ['al1', 'al2']);
    expect((read.lat, read.lon), (32.0853, 34.7818));
    expect(read.saver, isTrue);
    expect(read.thumb?.id, 't1');
    // Nothing the suite reader writes back is lost or renamed.
    expect(read.toJson(), written.toJson());
  });

  test('a plain photo with no extras reads the same there', () {
    final written = CameraMedia(
      id: 'm2',
      type: 'photo',
      mime: 'image/jpeg',
      takenAt: takenAt,
      size: 4,
      file: ref('f2', 4),
    );
    final json = cameraMediaCollection.encode(written);
    final read = suite.CameraMedia.fromJson('m2', json, takenAt);
    expect(read.isVideo, isFalse);
    expect(read.parts, isEmpty);
    expect(read.favourite, isFalse);
    expect(read.albums, isEmpty);
    expect(read.lat, isNull);
    expect(read.saver, isFalse);
    expect(read.thumb, isNull);
    expect(read.toJson(), written.toJson());
  });

  test('what the suite reader writes reads the same in Camera', () {
    final shared = suite.CameraMedia(
      id: 'm3',
      type: 'photo',
      mime: 'image/heic',
      takenAt: takenAt,
      size: 8,
      file: ref('f3', 8),
      favourite: true,
      albums: const ['al1'],
      thumb: ref('t3', 1),
    );
    final json = suite.cameraMediaCollection.encode(shared);
    expect(cameraMediaCollection.owns(json), isTrue);
    final back = CameraMedia.fromJson('m3', json, takenAt);
    expect(back.toJson(), shared.toJson());
  });

  test('albums read the same both ways', () {
    const album = CameraAlbum(id: 'al1', name: 'Trip');
    final json = cameraAlbumCollection.encode(album);
    expect(suite.cameraAlbumCollection.owns(json), isTrue);
    final read = suite.CameraAlbum.fromJson('al1', json, takenAt);
    expect((read.id, read.name), ('al1', 'Trip'));
    final back = CameraAlbum.fromJson(
      'al1',
      suite.cameraAlbumCollection.encode(read),
      takenAt,
    );
    expect(back.toJson(), album.toJson());
  });
}
