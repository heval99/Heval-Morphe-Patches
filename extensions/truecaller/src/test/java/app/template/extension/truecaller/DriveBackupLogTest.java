package app.template.extension.truecaller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;

import org.junit.Test;

/** What a failed Drive backup leaves in logcat for a bug report (#268). */
public class DriveBackupLogTest {
    private static final String UPLOAD =
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&upload_id=ABPtcPqSECRETsecret0123456789";

    @Test
    public void anUploadAddressKeepsOnlyItsHost() {
        assertEquals("410 Gone\nPUT https://www.googleapis.com/...", DriveBackupLog.redact("410 Gone\nPUT " + UPLOAD));
        assertEquals("\"location\": \"https://a.example/...\"", DriveBackupLog.redact("\"location\": \"https://a.example/x?y=1\""));
        assertEquals("https://a.example/...", DriveBackupLog.redact("https://a.example?upload_id=1"));
    }

    @Test
    public void mailAddressesAndIdsAreLeftOut() {
        assertEquals("File not found: <id>. for <mail>",
                DriveBackupLog.redact("File not found: 1aBcDeFgHiJkLmNoPqRsTuVwXyZ012345. for some.one@example.com"));
        assertEquals("storageQuotaExceeded", DriveBackupLog.redact("storageQuotaExceeded"));
    }

    @Test
    public void causesAreLoggedWithoutTheirAddresses() {
        String text = DriveBackupLog.describe(new RuntimeException("backup failed", new IOException("PUT " + UPLOAD)));
        assertTrue(text.startsWith("java.lang.RuntimeException: backup failed\n    at "));
        assertTrue(text.contains("\nCaused by: java.io.IOException: PUT https://www.googleapis.com/...\n"));
        assertFalse(text.contains("upload_id"));
    }

    @Test
    public void aLongMessageIsCutAndNothingThrows() {
        assertTrue(DriveBackupLog.redact(new String(new char[2000]).replace('\0', ' ')).length() < 700);
        assertEquals("", DriveBackupLog.describe(null));
        DriveBackupLog.failed(null);
    }
}
