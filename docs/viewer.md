# The finished sphere

**GPano metadata.** [`GPanoXmpInjector`](../app/src/main/java/com/n30dyn4m1c/photosphere/metadata/GPanoXmpInjector.kt)
is what makes the output a *360 photo* rather than a wide picture: Google
Photos, Facebook and friends switch to a sphere viewer on an XMP packet in the
`GPano` namespace, and `ExifInterface` writes EXIF only. It walks the JPEG's
marker segments, drops any XMP already present, splices an `APP1` segment in
after JFIF/Exif, and copies every remaining byte — tables, frame header and the
entropy-coded scan — through verbatim. **Nothing is decoded or re-encoded**, so
tagging costs no image quality on a file that has already been through one
generation of JPEG on the way in. Eight properties are written:
`UsePanoramaViewer`, `ProjectionType`, `FullPano{Width,Height}Pixels` and the
four `CroppedArea*` values, which cover the whole image because the renderer
draws straight into a full 2:1 canvas and leaves what the capture never reached
black. It is plain `java.io`, so it is covered by local unit tests that assert
the image data comes out byte-identical.

**The result screen.** [`PanoramaResultScreen`](../app/src/main/java/com/n30dyn4m1c/photosphere/result/PanoramaResultScreen.kt)
shows a pannable sphere preview and automatically publishes completed captures to
`Pictures/360Panoramas`. Imports and diagnostic renders still offer an explicit
export. Monochrome icons identify fullscreen, share, new photo, and the ZIP archive
of originals with poses. A successful automatic save needs no persistent status
label; progress and failures remain visible.

Both **New photo** and system Back use the same current save state. They wait for
active work, then leave immediately if saved or confirm discard if unsaved. The
back callback uses a fresh lambda: a local callable reference retained the first
composition's busy flags and could claim to be saving hours after completion.
`ResultLifecycleTest` reproduces this failure with the old callback and passes
with the corrected one; it also checks both exit routes and reads the published
image after deleting the cache file.

**Recent photos** are queried from MediaStore on resume, including after process
restart. They no longer depend on a scan of temporary cache files. Raw frame and
little-planet exports are excluded from the sphere list. The system picker remains
available for panoramas from other sources.

**Export.** [`MediaExporter`](../app/src/main/java/com/n30dyn4m1c/photosphere/storage/MediaExporter.kt)
copies the file into `Pictures/360Panoramas` through MediaStore. From API 29 the
row is inserted with `IS_PENDING = 1`, the bytes are streamed into the URI
MediaStore hands back, and `IS_PENDING` is cleared only once the copy finishes,
so a half-written JPEG is never visible in the gallery. On API 26–28 there is no
`RELATIVE_PATH` and no pending flag, so the file is written into the public
Pictures directory and the row points at it with `DATA` — that path is why
`WRITE_EXTERNAL_STORAGE` is requested on exactly those versions. Either way it
is a byte copy, not a re-encode, which is what keeps the GPano packet intact.

**Share** sends the same JPEG through `Intent.ACTION_SEND`. The cache is
private, and a `file://` URI would throw `FileUriExposedException` on anything
since API 24, so it travels as a `content://` URI from the app's `FileProvider`
(`res/xml/file_paths.xml` exposes `cacheDir/spheres/` and nothing else) with a
read grant attached.
