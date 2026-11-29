package io.github.arthurcoode.arena.core.submission;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Leitor mínimo de zip a partir do <em>central directory</em>.
 *
 * <p>Por que não {@code java.util.zip}? Dois motivos:
 * <ul>
 *   <li>o {@code ZipEntry} não expõe os atributos externos, que é onde o zip marca um symlink
 *       (a seção 11.3 manda rejeitar);</li>
 *   <li>o {@code ZipInputStream} lê os cabeçalhos <em>locais</em>, que podem discordar do
 *       central directory ("zip confusion"). Aqui a lista de entradas validada é exatamente a
 *       lista extraída.</li>
 * </ul>
 *
 * <p>Suporta só o necessário para submissões de até 256 KB: métodos stored (0) e deflate (8),
 * sem criptografia e sem ZIP64. Qualquer outra coisa é {@code INVALID_ZIP}.
 */
final class ZipArchive {

    private static final int EOCD_SIGNATURE = 0x06054b50;
    private static final int CENTRAL_SIGNATURE = 0x02014b50;
    private static final int LOCAL_SIGNATURE = 0x04034b50;
    private static final int EOCD_MIN_SIZE = 22;
    private static final int MAX_COMMENT = 0xFFFF;
    private static final int FLAG_ENCRYPTED = 1;
    private static final int FLAG_UTF8 = 1 << 11;
    private static final int METHOD_STORED = 0;
    private static final int METHOD_DEFLATE = 8;
    private static final int UNIX_FILE_TYPE_MASK = 0170000; // octal (S_IFMT)
    private static final int UNIX_SYMLINK = 0120000;        // octal (S_IFLNK)

    private final byte[] data;
    private final List<Entry> entries;

    record Entry(String name, int flags, int method, long crc, long compressedSize, long size,
                 int externalAttributes, long localHeaderOffset) {

        boolean isDirectory() {
            return name.endsWith("/");
        }

        boolean isSymlink() {
            return ((externalAttributes >>> 16) & UNIX_FILE_TYPE_MASK) == UNIX_SYMLINK;
        }
    }

    private ZipArchive(byte[] data, List<Entry> entries) {
        this.data = data;
        this.entries = entries;
    }

    List<Entry> entries() {
        return entries;
    }

    static ZipArchive read(byte[] data) {
        int eocd = findEndOfCentralDirectory(data);
        int total = u16(data, eocd + 10);
        long centralSize = u32(data, eocd + 12);
        long centralOffset = u32(data, eocd + 16);
        if (total == 0xFFFF || centralOffset == 0xFFFFFFFFL || centralSize == 0xFFFFFFFFL) {
            throw invalid("ZIP64 não é suportado");
        }
        List<Entry> entries = new ArrayList<>();
        int position = checkedOffset(centralOffset, data.length);
        for (int i = 0; i < total; i++) {
            require(data, position, 46);
            if (i32(data, position) != CENTRAL_SIGNATURE) {
                throw invalid("central directory corrompido");
            }
            int flags = u16(data, position + 8);
            int method = u16(data, position + 10);
            long crc = u32(data, position + 16);
            long compressedSize = u32(data, position + 20);
            long size = u32(data, position + 24);
            int nameLength = u16(data, position + 28);
            int extraLength = u16(data, position + 30);
            int commentLength = u16(data, position + 32);
            int externalAttributes = i32(data, position + 38);
            long localOffset = u32(data, position + 42);
            require(data, position + 46, nameLength);
            String name = decodeName(data, position + 46, nameLength, (flags & FLAG_UTF8) != 0);
            entries.add(new Entry(name, flags, method, crc, compressedSize, size, externalAttributes, localOffset));
            position += 46 + nameLength + extraLength + commentLength;
        }
        return new ZipArchive(data, List.copyOf(entries));
    }

    /**
     * Descompacta a entrada, lendo no máximo {@code limit + 1} bytes: um zip bomb nunca chega a
     * ocupar mais memória que o limite. O CRC só é conferido quando a entrada é lida inteira.
     */
    byte[] read(Entry entry, int limit) {
        if ((entry.flags() & FLAG_ENCRYPTED) != 0) {
            throw invalid("entradas criptografadas não são suportadas: " + entry.name());
        }
        int local = checkedOffset(entry.localHeaderOffset(), data.length);
        require(data, local, 30);
        if (i32(data, local) != LOCAL_SIGNATURE) {
            throw invalid("cabeçalho local corrompido: " + entry.name());
        }
        int start = local + 30 + u16(data, local + 26) + u16(data, local + 28);
        int compressed = checkedOffset(entry.compressedSize(), data.length);
        require(data, start, compressed);

        byte[] content = switch (entry.method()) {
            case METHOD_STORED -> java.util.Arrays.copyOfRange(data, start, start + Math.min(compressed, limit + 1));
            case METHOD_DEFLATE -> inflate(start, compressed, limit + 1, entry.name());
            default -> throw invalid("método de compressão não suportado em " + entry.name());
        };
        if (content.length <= limit) {
            CRC32 crc = new CRC32();
            crc.update(content);
            if (crc.getValue() != entry.crc() || content.length != entry.size()) {
                throw invalid("CRC ou tamanho não confere em " + entry.name());
            }
        }
        return content;
    }

    private byte[] inflate(int start, int length, int maxOutput, String name) {
        Inflater inflater = new Inflater(true); // nowrap: deflate "cru", como no zip
        try {
            inflater.setInput(data, start, length);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while (!inflater.finished() && out.size() < maxOutput) {
                int produced = inflater.inflate(buffer, 0, Math.min(buffer.length, maxOutput - out.size()));
                // Um arquivo vazio termina com 0 bytes produzidos: só é erro se NÃO terminou.
                if (produced == 0 && !inflater.finished() && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw invalid("dados comprimidos truncados em " + name);
                }
                out.write(buffer, 0, produced);
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            throw invalid("dados comprimidos inválidos em " + name);
        } finally {
            inflater.end();
        }
    }

    private static int findEndOfCentralDirectory(byte[] data) {
        int lowest = Math.max(0, data.length - EOCD_MIN_SIZE - MAX_COMMENT);
        for (int position = data.length - EOCD_MIN_SIZE; position >= lowest; position--) {
            if (i32(data, position) == EOCD_SIGNATURE) {
                return position;
            }
        }
        throw invalid("o arquivo não é um zip válido");
    }

    private static String decodeName(byte[] data, int offset, int length, boolean utf8) {
        if (!utf8) {
            for (int i = offset; i < offset + length; i++) {
                if (data[i] < 0) {
                    // Sem a flag UTF-8, cada ferramenta decodifica de um jeito (cp437, cp1252...).
                    throw new SubmissionRejectedException("INVALID_PATH",
                            "nome de arquivo não ASCII sem a flag UTF-8 do zip");
                }
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data, offset, length))
                    .toString();
        } catch (CharacterCodingException e) {
            throw invalid("nome de arquivo com UTF-8 inválido");
        }
    }

    private static int checkedOffset(long value, int length) {
        if (value < 0 || value > length) {
            throw invalid("deslocamento fora do arquivo");
        }
        return (int) value;
    }

    private static void require(byte[] data, int offset, int length) {
        if (offset < 0 || length < 0 || (long) offset + length > data.length) {
            throw invalid("o arquivo zip está truncado");
        }
    }

    private static SubmissionRejectedException invalid(String message) {
        return new SubmissionRejectedException("INVALID_ZIP", message);
    }

    private static int u16(byte[] data, int offset) {
        require(data, offset, 2);
        return (data[offset] & 0xFF) | (data[offset + 1] & 0xFF) << 8;
    }

    private static int i32(byte[] data, int offset) {
        if (offset < 0 || offset + 4 > data.length) {
            return 0;
        }
        return (data[offset] & 0xFF) | (data[offset + 1] & 0xFF) << 8
                | (data[offset + 2] & 0xFF) << 16 | (data[offset + 3] & 0xFF) << 24;
    }

    private static long u32(byte[] data, int offset) {
        require(data, offset, 4);
        return i32(data, offset) & 0xFFFFFFFFL;
    }
}
