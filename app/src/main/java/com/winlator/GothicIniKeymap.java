package com.winlator;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Ustawia w Gothic.ini układ klawiszy, pod który jest zrobiony dotykowy profil "Gothic" (ikony bez liter).
 * Zmieniane są tylko wpisy poniżej; reszta pliku zostaje bez zmian. Przed pierwszą zmianą
 * powstaje kopia Gothic.ini.gothwin-backup.
 *
 * Format wpisów Gothica: każdy klawisz to kod DirectInput (DIK) zapisany jako 2 bajty little-endian
 * w hex, np. keyUp=c8001100 to strzałka w górę (0x00C8) + W (0x0011). 0c02 to lewy przycisk myszy.
 */
public final class GothicIniKeymap {
    private static final String[][] KEYS = {
        {"keyEnd",         "0100"},          // Esc
        {"keyUp",          "c8001100"},      // strzałka w górę + W
        {"keyDown",        "d0001f00"},      // strzałka w dół + S
        {"keyLeft",        "cb00"},          // strzałka w lewo (obrót / cios z lewej z akcją)
        {"keyRight",       "cd00"},          // strzałka w prawo (obrót / cios z prawej z akcją)
        {"keyStrafeLeft",  "1e00"},          // A
        {"keyStrafeRight", "2000"},          // D
        {"keyAction",      "1d000c02"},      // lewy Ctrl + lewy przycisk myszy
        {"keySlow",        "2a00"},          // lewy Shift (chód / bieg)
        {"keySMove",       "3800"},          // lewy Alt (skok)
        {"keyWeapon",      "3900"},          // spacja (dobycie broni)
        {"keySneak",       "2d00"},          // X (skradanie)
        {"keyLockTarget",  "1000"},          // Q (namierzanie celu)
        {"keyInventory",   "0f00"},          // Tab
        {"keyShowStatus",  "3000"},          // B
        {"keyShowLog",     "3100"},          // N
        {"keyShowMap",     "3200"},          // M
        {"keyHeal",        "2300"},          // H (mikstura leczenia)
        {"keyPotion",      "1900"},          // P (mikstura many)
    };

    private static final String[][] GAME = {
        {"enableMouse",        "1"},  // kamera przeciąganiem palca = ruch myszy
        {"useGothic1Controls", "1"},  // walka: akcja + kierunek (przyciski ciosów w profilu)
    };

    private GothicIniKeymap() {}

    /** Zwraca null przy sukcesie albo komunikat błędu. */
    public static String apply(File exeFile) {
        File systemDir = exeFile.getParentFile();
        File ini = systemDir != null ? findIgnoreCase(systemDir, "Gothic.ini") : null;
        if (ini == null) return "Brak Gothic.ini – uruchom grę raz, a klawisze ustawią się przy następnym starcie";

        try {
            // Gothic.ini jest w Windows-1252; ISO-8859-1 przenosi każdy bajt 1:1, więc nic nie zepsujemy.
            String content = new String(Files.readAllBytes(ini.toPath()), StandardCharsets.ISO_8859_1);
            File backup = new File(systemDir, "Gothic.ini.gothwin-backup");
            if (!backup.exists()) Files.copy(ini.toPath(), backup.toPath());

            String newline = content.contains("\r\n") ? "\r\n" : "\n";
            List<String> lines = new ArrayList<>(Arrays.asList(content.split("\r?\n", -1)));
            // split z -1 zostawia pusty element po końcowym znaku nowej linii; odtworzymy go przy zapisie.
            boolean trailingNewline = !lines.isEmpty() && lines.get(lines.size() - 1).isEmpty();
            if (trailingNewline) lines.remove(lines.size() - 1);

            setValues(lines, "GAME", GAME);
            setValues(lines, "KEYS", KEYS);

            String result = String.join(newline, lines) + (trailingNewline ? newline : "");
            if (!result.equals(content)) Files.write(ini.toPath(), result.getBytes(StandardCharsets.ISO_8859_1));
            return null;
        }
        catch (IOException e) {
            return "Nie udało się zapisać Gothic.ini: " + e.getMessage();
        }
    }

    private static void setValues(List<String> lines, String section, String[][] values) {
        int start = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).trim().equalsIgnoreCase("[" + section + "]")) {
                start = i;
                break;
            }
        }
        if (start == -1) {
            lines.add("");
            lines.add("[" + section + "]");
            start = lines.size() - 1;
        }

        int end = start + 1;
        while (end < lines.size() && !lines.get(end).trim().startsWith("[")) end++;

        for (String[] kv : values) {
            boolean found = false;
            for (int i = start + 1; i < end; i++) {
                String line = lines.get(i);
                int eq = line.indexOf('=');
                if (eq > 0 && line.substring(0, eq).trim().equalsIgnoreCase(kv[0])) {
                    lines.set(i, kv[0] + "=" + kv[1]);
                    found = true;
                    break;
                }
            }
            if (!found) {
                // Wstawiamy przed pustymi liniami kończącymi sekcję, żeby nie rozbijać odstępów.
                int insertAt = end;
                while (insertAt > start + 1 && lines.get(insertAt - 1).trim().isEmpty()) insertAt--;
                lines.add(insertAt, kv[0] + "=" + kv[1]);
                end++;
            }
        }
    }

    private static File findIgnoreCase(File dir, String name) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) return f;
        }
        return null;
    }
}
