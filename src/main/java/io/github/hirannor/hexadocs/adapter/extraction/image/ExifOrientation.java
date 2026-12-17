package io.github.hirannor.hexadocs.adapter.extraction.image;

/**
 * Reads the EXIF orientation tag (0x0112) of a JPEG file. Java's image decoder ignores it, so a phone photo taken
 * sideways is decoded sideways. Malformed or missing metadata yields {@link #UPRIGHT}.
 */
final class ExifOrientation {

    static final int UPRIGHT = 1;

    private static final int ORIENTATION_TAG = 0x0112;
    private static final int SOI = 0xd8;
    private static final int SOS = 0xda;
    private static final int EOI = 0xd9;
    private static final int APP1 = 0xe1;
    private static final byte[] EXIF_HEADER = {'E', 'x', 'i', 'f', 0, 0};

    /**
     * @return the orientation (1–8) declared by the file, or {@link #UPRIGHT} when there is none
     */
    int read(final byte[] file) {
        if (file == null || file.length < 4 || unsigned(file, 0) != 0xff || unsigned(file, 1) != SOI) {
            return UPRIGHT;
        }

        int offset = 2;

        while (offset + 4 <= file.length && unsigned(file, offset) == 0xff) {
            final int marker = unsigned(file, offset + 1);

            if (marker == SOS || marker == EOI) {
                return UPRIGHT;
            }

            final int length = (unsigned(file, offset + 2) << 8) | unsigned(file, offset + 3);

            if (length < 2) {
                return UPRIGHT;
            }

            final int segmentStart = offset + 4;
            final int segmentEnd = Math.min(file.length, offset + 2 + length);

            if (marker == APP1 && hasExifHeader(file, segmentStart, segmentEnd)) {
                return orientation(file, segmentStart + EXIF_HEADER.length, segmentEnd);
            }

            offset += 2 + length;
        }

        return UPRIGHT;
    }

    private boolean hasExifHeader(final byte[] file, final int start, final int end) {
        if (end - start < EXIF_HEADER.length) {
            return false;
        }

        for (int i = 0; i < EXIF_HEADER.length; i++) {
            if (file[start + i] != EXIF_HEADER[i]) {
                return false;
            }
        }

        return true;
    }

    private int orientation(final byte[] file, final int tiff, final int end) {
        if (tiff + 8 > end) {
            return UPRIGHT;
        }

        final boolean littleEndian;

        if (file[tiff] == 'I' && file[tiff + 1] == 'I') {
            littleEndian = true;
        } else if (file[tiff] == 'M' && file[tiff + 1] == 'M') {
            littleEndian = false;
        } else {
            return UPRIGHT;
        }

        final long ifdOffset = u32(file, tiff + 4, littleEndian);

        if (ifdOffset < 8 || tiff + ifdOffset + 2 > end) {
            return UPRIGHT;
        }

        final int ifd = (int) (tiff + ifdOffset);
        final int entries = u16(file, ifd, littleEndian);

        for (int i = 0; i < entries; i++) {
            final int entry = ifd + 2 + i * 12;

            if (entry + 12 > end) {
                return UPRIGHT;
            }

            if (u16(file, entry, littleEndian) == ORIENTATION_TAG) {
                final int value = u16(file, entry + 8, littleEndian);
                return value >= 1 && value <= 8 ? value : UPRIGHT;
            }
        }

        return UPRIGHT;
    }

    private static int unsigned(final byte[] bytes, final int index) {
        return bytes[index] & 0xff;
    }

    private static int u16(final byte[] bytes, final int index, final boolean littleEndian) {
        return littleEndian
                ? unsigned(bytes, index) | (unsigned(bytes, index + 1) << 8)
                : (unsigned(bytes, index) << 8) | unsigned(bytes, index + 1);
    }

    private static long u32(final byte[] bytes, final int index, final boolean littleEndian) {
        final long first = u16(bytes, index, littleEndian);
        final long second = u16(bytes, index + 2, littleEndian);
        return littleEndian ? first | (second << 16) : (first << 16) | second;
    }
}
