package app.template.extension.truecaller.theme;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;

/**
 * Writes a minimal resources.arsc that gives new values to existing colour resources (the format of
 * AOSP's ResourceTypes.h), for a ResourcesLoader. One package, one type, the default configuration.
 */
final class ColourTable {

    private static final int CONFIG_SIZE = 64;

    private static final int PACKAGE_HEADER = 288;

    private static final int NO_ENTRY = 0xFFFFFFFF;

    private ColourTable() {
    }

    /** A colour resource's entry name and its new value. */
    static final class Entry {
        final String name;

        final int argb;

        Entry(String name, int argb) {
            this.name = name;
            this.argb = argb;
        }
    }

    /** @param colours new values by resource id; every id has the same package and type. */
    static byte[] write(String packageName, SortedMap<Integer, Entry> colours) {
        final int first = colours.firstKey();
        final int packageId = first >>> 24;
        final int typeId = first >> 16 & 0xFF;
        final int count = (colours.lastKey() & 0xFFFF) + 1;

        final List<String> types = new ArrayList<>();
        for (int type = 1; type < typeId; type++) {
            types.add("?" + type);
        }
        types.add("color");
        final List<String> names = new ArrayList<>();
        for (Entry entry : colours.values()) {
            names.add(entry.name);
        }
        final byte[] typeStrings = strings(types);
        final byte[] keyStrings = strings(names);

        final ByteBuffer spec = buffer(16 + 4 * count);
        header(spec, 0x0202, 16, spec.capacity());
        spec.put((byte) typeId).put((byte) 0).putShort((short) 0).putInt(count);

        final int headerSize = 20 + CONFIG_SIZE;
        final int entriesStart = headerSize + 4 * count;
        final ByteBuffer type = buffer(entriesStart + 16 * colours.size());
        header(type, 0x0201, headerSize, type.capacity());
        type.put((byte) typeId).put((byte) 0).putShort((short) 0).putInt(count).putInt(entriesStart).putInt(CONFIG_SIZE);
        for (int index = 0; index < count; index++) {
            type.putInt(headerSize + 4 * index, NO_ENTRY);
        }
        int key = 0;
        for (Map.Entry<Integer, Entry> colour : colours.entrySet()) {
            type.putInt(headerSize + 4 * (colour.getKey() & 0xFFFF), 16 * key);
            type.position(entriesStart + 16 * key);
            type.putShort((short) 8).putShort((short) 0).putInt(key); // ResTable_entry
            type.putShort((short) 8).put((byte) 0).put((byte) 0x1C).putInt(colour.getValue().argb); // #aarrggbb
            key++;
        }

        final int packageSize = PACKAGE_HEADER + typeStrings.length + keyStrings.length + spec.capacity() + type.capacity();
        final ByteBuffer pack = buffer(PACKAGE_HEADER);
        header(pack, 0x0200, PACKAGE_HEADER, packageSize);
        pack.putInt(packageId);
        for (int index = 0; index < 127 && index < packageName.length(); index++) {
            pack.putChar(12 + 2 * index, packageName.charAt(index));
        }
        pack.position(12 + 256);
        pack.putInt(PACKAGE_HEADER).putInt(0).putInt(PACKAGE_HEADER + typeStrings.length).putInt(0).putInt(0);

        final byte[] noStrings = strings(new ArrayList<>());
        final ByteBuffer table = buffer(12);
        header(table, 0x0002, 12, 12 + noStrings.length + packageSize);
        table.putInt(1);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : new byte[][] { table.array(), noStrings, pack.array(), typeStrings, keyStrings, spec.array(),
                type.array() }) {
            out.write(part, 0, part.length);
        }
        return out.toByteArray();
    }

    /** A UTF-8 string pool; the strings are short ASCII names. */
    private static byte[] strings(List<String> values) {
        final ByteArrayOutputStream data = new ByteArrayOutputStream();
        final ByteBuffer offsets = buffer(4 * values.size());
        for (String value : values) {
            offsets.putInt(data.size());
            final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > 127 || bytes.length != value.length()) {
                throw new IllegalArgumentException("Not a short ASCII name: " + value);
            }
            data.write(bytes.length);
            data.write(bytes.length);
            data.write(bytes, 0, bytes.length);
            data.write(0);
        }
        while (data.size() % 4 != 0) {
            data.write(0);
        }
        final int start = 28 + offsets.capacity();
        final ByteBuffer pool = buffer(start + data.size());
        header(pool, 0x0001, 28, pool.capacity());
        pool.putInt(values.size()).putInt(0).putInt(0x100).putInt(values.isEmpty() ? 0 : start).putInt(0);
        pool.put(offsets.array()).put(data.toByteArray());
        return pool.array();
    }

    private static void header(ByteBuffer chunk, int type, int headerSize, int size) {
        chunk.putShort((short) type).putShort((short) headerSize).putInt(size);
    }

    private static ByteBuffer buffer(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }
}
