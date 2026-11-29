package io.github.arthurcoode.arena.core.submission;

import io.github.arthurcoode.arena.core.TestSupport;
import io.github.arthurcoode.arena.core.kit.KitLimits;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Ataques de zip da seção 11.4 (zip slip, zip bomb) e demais regras da 11.3. */
class SubmissionExtractorTest {

    private static final KitLimits LIMITS = TestSupport.limits(2000, 20000);

    private final SubmissionExtractor extractor = new SubmissionExtractor();

    @TempDir
    Path temp;

    // ---------- utilitários para montar zips ----------

    private static byte[] zip(Map<String, String> files) throws Exception {
        return zip(files, ZipEntry.DEFLATED);
    }

    private static byte[] zip(Map<String, String> files, int method) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            for (var file : files.entrySet()) {
                byte[] content = file.getValue().getBytes(StandardCharsets.UTF_8);
                ZipEntry entry = new ZipEntry(file.getKey());
                entry.setMethod(method);
                if (method == ZipEntry.STORED) {
                    CRC32 crc = new CRC32();
                    crc.update(content);
                    entry.setSize(content.length);
                    entry.setCrc(crc.getValue());
                }
                out.putNextEntry(entry);
                out.write(content);
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static Map<String, String> files(String... namesAndContents) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < namesAndContents.length; i += 2) {
            map.put(namesAndContents[i], namesAndContents[i + 1]);
        }
        return map;
    }

    /** Offset do registro do central directory cujo nome é {@code name}. */
    private static int centralRecord(byte[] zip, String name) {
        byte[] target = name.getBytes(StandardCharsets.UTF_8);
        for (int i = 0; i + 46 < zip.length; i++) {
            if (zip[i] == 0x50 && zip[i + 1] == 0x4b && zip[i + 2] == 0x01 && zip[i + 3] == 0x02) {
                int nameLength = (zip[i + 28] & 0xFF) | (zip[i + 29] & 0xFF) << 8;
                if (nameLength == target.length
                        && java.util.Arrays.equals(zip, i + 46, i + 46 + nameLength, target, 0, target.length)) {
                    return i;
                }
            }
        }
        throw new IllegalArgumentException("entrada não encontrada: " + name);
    }

    private Path extract(byte[] zip) {
        return extractor.extract(zip, LIMITS, temp.resolve("job")).directory();
    }

    private void assertRejected(byte[] zip, String code) {
        assertThatThrownBy(() -> extract(zip))
                .isInstanceOf(SubmissionRejectedException.class)
                .satisfies(e -> assertThat(((SubmissionRejectedException) e).code()).isEqualTo(code));
    }

    // ---------- casos válidos ----------

    @Test
    void extraiZipSimples() throws Exception {
        SubmissionExtractor.Extracted extracted = extractor.extract(
                zip(files("main.py", "print(1)", "tasks.py", "x = 1")), LIMITS, temp.resolve("job"));
        assertThat(extracted.files()).containsExactly("main.py", "tasks.py");
        assertThat(Files.readString(extracted.directory().resolve("main.py"))).isEqualTo("print(1)");
        assertThat(extracted.sha256()).hasSize(64);
    }

    @Test
    void aceitaZipStored() throws Exception {
        Path dir = extract(zip(files("main.py", "print(1)"), ZipEntry.STORED));
        assertThat(Files.readString(dir.resolve("main.py"))).isEqualTo("print(1)");
    }

    @Test
    void removeAPastaRaizUnica() throws Exception {
        Path dir = extract(zip(files("minha-solucao/", "", "minha-solucao/main.py", "a", "minha-solucao/lib/x.py", "b")));
        assertThat(dir.resolve("main.py")).exists();
        assertThat(dir.resolve("lib/x.py")).exists();
        assertThat(dir.resolve("minha-solucao")).doesNotExist();
    }

    // ---------- ataques e recusas ----------

    @Test
    void zipSlipERecusadoAntesDeEscreverQualquerCoisa() throws Exception {
        assertRejected(zip(files("main.py", "", "../../evil.py", "x=1")), "INVALID_PATH");
        assertThat(temp.resolve("job")).doesNotExist();
        assertThat(temp.getParent().resolve("evil.py")).doesNotExist();
    }

    @Test
    void caminhoAbsolutoEDriveDoWindowsSaoRecusados() throws Exception {
        assertRejected(zip(files("main.py", "", "/etc/evil.py", "x")), "INVALID_PATH");
        assertRejected(zip(files("main.py", "", "C:/evil.py", "x")), "INVALID_PATH");
    }

    @Test
    void barraInvertidaERecusada() throws Exception {
        assertRejected(zip(files("main.py", "", "lib\\x.py", "x")), "INVALID_PATH");
    }

    @Test
    void symlinkERecusado() throws Exception {
        byte[] zip = zip(files("main.py", "", "link.py", "/etc/passwd"));
        int record = centralRecord(zip, "link.py");
        int symlinkAttributes = 0120777 << 16; // S_IFLNK | 0777, nos 16 bits altos
        for (int i = 0; i < 4; i++) {
            zip[record + 38 + i] = (byte) (symlinkAttributes >>> (8 * i));
        }
        assertRejected(zip, "SYMLINK");
    }

    @Test
    void entradaRepetidaERecusada() throws Exception {
        byte[] zip = zip(files("main.py", "", "a.py", "1", "b.py", "2"));
        zip[centralRecord(zip, "b.py") + 46] = 'a'; // renomeia b.py para a.py no central directory
        assertRejected(zip, "DUPLICATE_ENTRY");
    }

    @Test
    void semMainPyERecusado() throws Exception {
        assertRejected(zip(files("tasks.py", "")), "MISSING_MAIN");
        assertRejected(zip(files("a/main.py", "", "b/tasks.py", "")), "MISSING_MAIN");
    }

    @Test
    void pycacheERecusadoComDica() throws Exception {
        assertThatThrownBy(() -> extract(zip(files("main.py", "", "__pycache__/tasks.cpython-313.pyc", "x"))))
                .hasMessageContaining("EXTENSION_NOT_ALLOWED")
                .hasMessageContaining("apague a pasta __pycache__");
    }

    @Test
    void extensaoNaoPermitidaERecusada() throws Exception {
        assertRejected(zip(files("main.py", "", "run.sh", "rm -rf /")), "EXTENSION_NOT_ALLOWED");
        assertRejected(zip(files("main.py", "", ".py", "")), "EXTENSION_NOT_ALLOWED");
    }

    @Test
    void muitosArquivosERecusado() throws Exception {
        Map<String, String> many = files("main.py", "");
        for (int i = 0; i < LIMITS.maxFiles(); i++) {
            many.put("m" + i + ".py", "");
        }
        assertRejected(zip(many), "TOO_MANY_FILES");
    }

    @Test
    void zipGrandeDemaisERecusado() throws Exception {
        String random = new java.util.Random(42).ints(LIMITS.maxSubmissionBytes(), 'a', 'z' + 1)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
        assertRejected(zip(files("main.py", random), ZipEntry.STORED), "TOO_LARGE");
    }

    @Test
    void zipBombERecusado() throws Exception {
        // 5 MB de zeros comprimem para poucos KB: passa no limite do zip, estoura o descompactado.
        byte[] bomb = zip(files("main.py", "", "big.txt", "0".repeat(5_000_000)));
        assertThat(bomb.length).isLessThan(LIMITS.maxSubmissionBytes());
        assertRejected(bomb, "UNCOMPRESSED_TOO_LARGE");
    }

    @Test
    void arquivoQueNaoEZipERecusado() {
        assertRejected("isto não é um zip".getBytes(StandardCharsets.UTF_8), "INVALID_ZIP");
        assertRejected(new byte[0], "INVALID_ZIP");
    }

    @Test
    void crcAdulteradoERecusado() throws Exception {
        byte[] zip = zip(files("main.py", "print(1)"), ZipEntry.STORED);
        int local = 0; // primeira entrada começa no início
        int dataStart = local + 30 + "main.py".length();
        zip[dataStart] = 'X';
        assertRejected(zip, "INVALID_ZIP");
    }

    // ---------- empacotamento de pasta ----------

    @Test
    void empacotamentoDePastaEDeterministicoEIgnoraPycache() throws Exception {
        Path dir = temp.resolve("src");
        Files.createDirectories(dir.resolve("__pycache__"));
        Files.writeString(dir.resolve("main.py"), "print(1)");
        Files.writeString(dir.resolve("tasks.py"), "x = 1");
        Files.writeString(dir.resolve("__pycache__/tasks.cpython-313.pyc"), "lixo");

        byte[] first = DirectoryPackager.zip(dir);
        Files.setLastModifiedTime(dir.resolve("main.py"), java.nio.file.attribute.FileTime.fromMillis(0));
        byte[] second = DirectoryPackager.zip(dir);

        assertThat(first).isEqualTo(second);
        assertThat(extractor.extract(first, LIMITS, temp.resolve("job")).files()).containsExactly("main.py", "tasks.py");
    }
}
