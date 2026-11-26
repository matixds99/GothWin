package com.winlator;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import com.winlator.core.FileUtils;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.preference.PreferenceManager;

import com.winlator.box64.Box64Preset;
import com.winlator.container.AudioDrivers;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.DXWrappers;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.core.EnvVars;
import com.winlator.core.GeneralComponents;
import com.winlator.core.KeyValueSet;
import com.winlator.core.WineUtils;

import org.json.JSONObject;

import java.io.File;
import java.util.Locale;

/** Launcher for the Gothic container. The selected EXE is added from the container
 * file manager using its "Dodaj skrót" context-menu action. */
public class GothicLauncherFragment extends Fragment {
    private static final String PREF_CONTAINER_ID = "gothic_container_id";
    private static final String EXPECTED_SHORTCUT_NAME = "Gothic2.desktop";

    private SharedPreferences preferences;
    private Button btnConfigure;
    private ImageButton btnSettings;
    private ImageButton btnChangeLocation;
    private Button btnAction;
    private Button btnCopyToC;
    private volatile boolean copyCancelled;
    private TextView tvGameStatus;
    private TextView tvResolution;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.activity_gothic_launcher, parent, false);
        preferences = PreferenceManager.getDefaultSharedPreferences(requireContext());

        btnConfigure = view.findViewById(R.id.btnConfigure);
        btnSettings = view.findViewById(R.id.btnSettings);
        btnChangeLocation = view.findViewById(R.id.btnChangeLocation);
        btnAction = view.findViewById(R.id.btnAction);
        btnCopyToC = view.findViewById(R.id.btnCopyToC);
        tvGameStatus = view.findViewById(R.id.tvGameStatus);
        tvResolution = view.findViewById(R.id.tvResolution);

        btnConfigure.setOnClickListener(v -> createGothicContainer());
        btnSettings.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) ((MainActivity)getActivity()).showFragment(new GothicSettingsFragment());
        });
        btnChangeLocation.setOnClickListener(v -> {
            Container container = getGothicContainer();
            if (container != null) openContainerFileManager(container.id);
        });
        btnAction.setOnClickListener(v -> onMainAction());
        btnCopyToC.setOnClickListener(v -> copyGameToDriveC());
        updateUIStates();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        updateUIStates();
    }

    private Container getGothicContainer() {
        if (getContext() == null || preferences == null) return null;
        int containerId = preferences.getInt(PREF_CONTAINER_ID, -1);
        return new ContainerManager(requireContext()).getContainerById(containerId);
    }

    /** The actual container desktop is inside the container root, not files/containers/<id>. */
    @Nullable
    private File findGameShortcut(Container container) {
        if (container == null) return null;
        File desktopDir = new File(container.getUserDir(), "Desktop");
        File expected = new File(desktopDir, EXPECTED_SHORTCUT_NAME);
        if (expected.isFile()) return expected;

        File[] entries = desktopDir.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".desktop"));
        if (entries == null || entries.length == 0) return null;

        // This launcher is dedicated to Gothic. Prefer a shortcut whose name mentions it;
        // otherwise use the sole available desktop shortcut created from the selected EXE.
        for (File entry : entries) {
            if (entry.getName().toLowerCase(Locale.ROOT).contains("gothic")) return entry;
        }
        return entries.length == 1 ? entries[0] : null;
    }

    private void updateUIStates() {
        if (!isAdded() || btnConfigure == null || btnAction == null || tvGameStatus == null) return;

        Container container = getGothicContainer();
        File shortcut = findGameShortcut(container);
        if (tvResolution != null && container != null) {
            tvResolution.setText(container.getScreenSize().replace("x", " × "));
        }
        // Zębatka ustawień jest dostępna dopiero, gdy kontener istnieje.
        if (btnSettings != null) btnSettings.setVisibility(container != null ? View.VISIBLE : View.GONE);
        if (btnChangeLocation != null) btnChangeLocation.setVisibility(container != null ? View.VISIBLE : View.GONE);
        if (btnCopyToC != null) {
            String exePath = shortcut != null ? resolveExeUnixPath(container, shortcut) : null;
            btnCopyToC.setVisibility(exePath != null && !isOnDriveC(exePath) ? View.VISIBLE : View.GONE);
        }
        if (container == null) {
            btnConfigure.setText("Konfiguruj");
            btnConfigure.setEnabled(true);
            btnConfigure.setTextColor(Color.parseColor("#D8C79F"));
            btnAction.setEnabled(false);
            btnAction.setText("Utwórz kontener gry");
            btnAction.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#343944")));
            tvGameStatus.setText("Najpierw skonfiguruj środowisko gry.");
            tvGameStatus.setTextColor(Color.parseColor("#E5B765"));
        } else {
            btnConfigure.setText("✓ Gotowy");
            btnConfigure.setEnabled(false);
            btnConfigure.setTextColor(Color.parseColor("#82C99B"));
            btnAction.setEnabled(true);

            if (shortcut == null) {
                btnAction.setText("Wybierz plik EXE gry");
                btnAction.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#426D9D")));
                tvGameStatus.setText("Środowisko gotowe · dodaj skrót do pliku EXE, aby rozpocząć.");
                tvGameStatus.setTextColor(Color.parseColor("#E5B765"));
            } else {
                btnAction.setText("▶   URUCHOM GOTHIC");
                btnAction.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#92703B")));
                tvGameStatus.setText("GRA GOTOWA   ·   Skrót: " + shortcut.getName());
                tvGameStatus.setTextColor(Color.parseColor("#82C99B"));
            }
        }
    }

    private void onMainAction() {
        Container container = getGothicContainer();
        if (container == null) {
            Toast.makeText(requireContext(), "Najpierw utwórz kontener gry", Toast.LENGTH_SHORT).show();
            return;
        }

        File shortcut = findGameShortcut(container);
        if (shortcut == null) {
            openContainerFileManager(container.id);
        } else {
            launchGameShortcut(container, shortcut);
        }
    }

    private void launchGameShortcut(Container container, File shortcut) {
        if (!isAdded()) return;
        Intent intent = new Intent(requireContext(), XServerDisplayActivity.class);
        intent.putExtra("container_id", container.id);
        intent.putExtra("stretch_screen", preferences.getBoolean(GothicSettingsFragment.PREF_STRETCH_SCREEN, true));
        GothicSettingsFragment.ensureDefaultControlsProfile(preferences);
        intent.putExtra(GothicSettingsFragment.EXTRA_CONTROLS_PROFILE,
                preferences.getInt(GothicSettingsFragment.PREF_CONTROLS_PROFILE, GothicSettingsFragment.DEFAULT_CONTROLS_PROFILE_ID));

        // Uruchamiamy dokładnie tak samo jak przy pierwszym starcie po wyborze EXE
        // (exec_path), bo ta ścieżka działa. Parsowanie samego .desktop zostaje jako zapas.
        String execUnixPath = resolveExeUnixPath(container, shortcut);

        // Układ klawiszy pod ikonki profilu dotykowego (można wyłączyć w ustawieniach).
        if (execUnixPath != null && preferences.getBoolean(GothicSettingsFragment.PREF_APPLY_KEYMAP, true)) {
            String keymapError = GothicIniKeymap.apply(new File(execUnixPath));
            if (keymapError != null) Toast.makeText(requireContext(), keymapError, Toast.LENGTH_LONG).show();
        }

        if (execUnixPath != null) intent.putExtra("exec_path", execUnixPath);
        else intent.putExtra("shortcut_path", shortcut.getAbsolutePath());
        startActivity(intent);
    }

    private void createGothicContainer() {
        if (!isAdded()) return;
        btnConfigure.setEnabled(false);

        MainActivity activity = (MainActivity) getActivity();
        Context context = requireContext();
        try {
            if (activity != null) activity.preloaderDialog.show(R.string.starting_up);

            ContainerManager manager = new ContainerManager(context);
            JSONObject data = new JSONObject();
            data.put("name", "Gothic II - New Balance");
            data.put("screenSize", "1280x720");
            data.put("audioDriver", AudioDrivers.PULSEAUDIO);
            data.put("graphicsDriver", GraphicsDrivers.VORTEK + "," + GraphicsDrivers.DEFAULT_OPENGL_DRIVER);
            data.put("box64Preset", Box64Preset.GOTHIC);

            // DXVK 2.3.1 nie jest w paczce aplikacji (są tylko 1.10.3 i 2.4.1), więc ustawiamy
            // go tylko wtedy, gdy został wcześniej doinstalowany; inaczej zostaje wersja domyślna.
            data.put("dxwrapper", DXWrappers.DXVK);
            File dxvk231 = new File(GeneralComponents.getComponentDir(GeneralComponents.Type.DXVK, context), "dxvk-2.3.1.tzst");
            if (dxvk231.isFile()) data.put("dxwrapperConfig", "version=2.3.1,framerate=0");

            // DirectSound i DirectMusic: natywne Windows (1); pozostałe składniki domyślne.
            KeyValueSet wincomponents = new KeyValueSet(Container.DEFAULT_WINCOMPONENTS);
            wincomponents.put("directsound", "1");
            wincomponents.put("directmusic", "1");
            data.put("wincomponents", wincomponents.toString());

            // Domyślne zmienne Winlatora + WINEESYNC wyłączone. Ustawienia Box64 są w presecie "Gothic"
            // (zmienne kontenera nadpisują preset, więc ich tu nie dublujemy).
            EnvVars envVars = new EnvVars(Container.DEFAULT_ENV_VARS);
            envVars.put("WINEESYNC", "0");
            data.put("envVars", envVars.toString());

            manager.createContainerAsync(data, container -> {
                if (!isAdded()) return;
                if (activity != null) {
                    try { activity.preloaderDialog.close(); } catch (Exception ignored) {}
                }

                if (container == null) {
                    Toast.makeText(context, "Nie udało się utworzyć kontenera!", Toast.LENGTH_LONG).show();
                    btnConfigure.setEnabled(true);
                    updateUIStates();
                    return;
                }

                preferences.edit().putInt(PREF_CONTAINER_ID, container.id).apply();
                Toast.makeText(context, "Kontener utworzony pomyślnie", Toast.LENGTH_SHORT).show();
                updateUIStates();
                openContainerFileManager(container.id);
            });
        } catch (Exception e) {
            if (activity != null) {
                try { activity.preloaderDialog.close(); } catch (Exception ignored) {}
            }
            btnConfigure.setEnabled(true);
            Toast.makeText(context, "Błąd tworzenia kontenera: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void openContainerFileManager(int containerId) {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showFragment(new GothicContainerFileManagerFragment(containerId));
        }
    }

    /** Ścieżka unixowa do EXE gry: zapamiętana przy wyborze EXE, a w razie braku odczytana ze skrótu. */
    @Nullable
    private String resolveExeUnixPath(Container container, File shortcut) {
        String execUnixPath = preferences.getString("gothic_exe_unix_path", null);
        if (execUnixPath != null && !new File(execUnixPath).isFile()) execUnixPath = null;

        if (execUnixPath == null && container != null && shortcut != null) {
            try {
                Shortcut parsed = new Shortcut(container, shortcut);
                String dosPath = parsed.path;
                if (dosPath != null && dosPath.toLowerCase(Locale.ROOT).endsWith(".exe")) {
                    String unixPath = WineUtils.dosToUnixPath(dosPath, container);
                    if (unixPath != null && !unixPath.isEmpty() && new File(unixPath).isFile()) execUnixPath = unixPath;
                }
            } catch (Exception ignored) {}
        }
        return execUnixPath;
    }

    private static boolean isOnDriveC(String unixPath) {
        return unixPath.contains("/.wine/drive_c/");
    }

    // ---------------------------------------------------------------- kopiowanie gry na C:

    /**
     * Kopiuje folder gry z dysku D:/E: (pamięć współdzielona Androida, wolna przy wielu odczytach)
     * do C:\Games\<folder gry> w prywatnej pamięci aplikacji, z paskiem postępu, a potem
     * przestawia skrót na kopię. Oryginał zostaje nietknięty.
     */
    private void copyGameToDriveC() {
        Container container = getGothicContainer();
        File shortcut = findGameShortcut(container);
        String exePath = shortcut != null ? resolveExeUnixPath(container, shortcut) : null;
        if (container == null || exePath == null) {
            Toast.makeText(requireContext(), "Nie znaleziono pliku EXE gry", Toast.LENGTH_LONG).show();
            return;
        }

        File exeFile = new File(exePath);
        File exeDir = exeFile.getParentFile();
        if (exeDir == null) return;
        // Gothic trzyma EXE w podfolderze System, więc kopiujemy cały folder gry (rodzica System).
        File gameRoot = exeDir.getName().equalsIgnoreCase("system") && exeDir.getParentFile() != null
                ? exeDir.getParentFile() : exeDir;
        // Nie kopiujemy całego dysku (np. gdy gra leży bezpośrednio w Pobranych bez własnego folderu).
        for (com.winlator.container.Drive drive : container.drivesIterator()) {
            if (new File(drive.path).getAbsolutePath().equals(gameRoot.getAbsolutePath())) {
                Toast.makeText(requireContext(), "Gra musi być we własnym folderze, a nie w katalogu głównym dysku " + drive.letter + ":", Toast.LENGTH_LONG).show();
                return;
            }
        }
        File dstRoot = new File(container.getRootDir(), ".wine/drive_c/Games/" + gameRoot.getName());
        String relativeExe = exeFile.getAbsolutePath().substring(gameRoot.getAbsolutePath().length());
        File dstExe = new File(dstRoot, relativeExe);
        boolean dstExisted = dstRoot.exists();

        // --- okno postępu
        Context context = requireContext();
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad / 2, pad, 0);
        TextView tvStatus = new TextView(context);
        tvStatus.setText("Liczenie plików…");
        tvStatus.setTextSize(14);
        ProgressBar progressBar = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setIndeterminate(true);
        progressBar.setMax(1000);
        TextView tvDetail = new TextView(context);
        tvDetail.setTextSize(12);
        tvDetail.setSingleLine(true);
        tvDetail.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        content.addView(tvStatus);
        content.addView(progressBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(tvDetail);

        copyCancelled = false;
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Kopiowanie gry na dysk C:")
                .setView(content)
                .setCancelable(false)
                .setNegativeButton("Anuluj", (d, w) -> copyCancelled = true)
                .create();
        dialog.show();

        Activity activity = requireActivity();
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Context appContext = context.getApplicationContext();
        Handler ui = new Handler(Looper.getMainLooper());

        new Thread(() -> {
            String error = null;
            try {
                // 1. lista plików i łączny rozmiar
                ArrayList<File> files = new ArrayList<>();
                long totalBytes = collectFiles(gameRoot, files);
                if (copyCancelled) throw new InterruptedException();

                long freeBytes = container.getRootDir().getUsableSpace();
                if (totalBytes > freeBytes) {
                    throw new IOException("Za mało miejsca: potrzeba " + formatMB(totalBytes) + ", wolne " + formatMB(freeBytes));
                }

                ui.post(() -> {
                    progressBar.setIndeterminate(false);
                    tvStatus.setText("0 / " + formatMB(totalBytes));
                });

                // 2. kopiowanie z postępem w bajtach
                byte[] buffer = new byte[1024 * 1024];
                long copied = 0;
                long lastUpdate = 0;
                String rootPath = gameRoot.getAbsolutePath();
                for (int i = 0; i < files.size(); i++) {
                    File src = files.get(i);
                    File dst = new File(dstRoot, src.getAbsolutePath().substring(rootPath.length()));
                    File parent = dst.getParentFile();
                    if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                        throw new IOException("Nie można utworzyć folderu " + parent.getName());
                    }
                    try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            if (copyCancelled) throw new InterruptedException();
                            out.write(buffer, 0, read);
                            copied += read;

                            long now = System.currentTimeMillis();
                            if (now - lastUpdate > 150) {
                                lastUpdate = now;
                                final long c = copied;
                                final int fileIndex = i + 1;
                                final String name = src.getName();
                                ui.post(() -> {
                                    progressBar.setProgress(totalBytes > 0 ? (int)(c * 1000 / totalBytes) : 0);
                                    tvStatus.setText(formatMB(c) + " / " + formatMB(totalBytes)
                                            + "  (" + (totalBytes > 0 ? c * 100 / totalBytes : 0) + "%)");
                                    tvDetail.setText("Plik " + fileIndex + " / " + files.size() + ": " + name);
                                });
                            }
                        }
                    }
                    dst.setLastModified(src.lastModified());
                }

                if (!dstExe.isFile()) throw new IOException("Brak pliku EXE w kopii");
                error = GothicContainerFileManagerFragment.writeGothicShortcut(appContext, container, shortcut, dstExe.getAbsolutePath());
            } catch (InterruptedException e) {
                error = "Kopiowanie anulowane";
            } catch (Exception e) {
                error = "Błąd kopiowania: " + e.getMessage();
            }

            // Niedokończoną kopię usuwamy, ale tylko gdy folder docelowy nie istniał wcześniej.
            if (error != null && !dstExisted) FileUtils.delete(dstRoot);

            final String result = error;
            ui.post(() -> {
                activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                try { dialog.dismiss(); } catch (Exception ignored) {}
                Toast.makeText(appContext, result == null
                        ? "Gra skopiowana na C:\\Games\\" + gameRoot.getName() + ". Oryginał możesz usunąć."
                        : result, Toast.LENGTH_LONG).show();
                if (isAdded()) updateUIStates();
            });
        }, "GothicCopyToC").start();
    }

    /** Zbiera zwykłe pliki (bez dowiązań symbolicznych) i zwraca ich łączny rozmiar. */
    private long collectFiles(File dir, ArrayList<File> out) throws InterruptedException {
        long total = 0;
        File[] entries = dir.listFiles();
        if (entries == null) return 0;
        for (File entry : entries) {
            if (copyCancelled) throw new InterruptedException();
            if (FileUtils.isSymlink(entry)) continue;
            if (entry.isDirectory()) total += collectFiles(entry, out);
            else if (entry.isFile()) {
                out.add(entry);
                total += entry.length();
            }
        }
        return total;
    }

    private static String formatMB(long bytes) {
        return String.format(Locale.ROOT, "%.0f MB", bytes / (1024.0 * 1024.0));
    }
}
