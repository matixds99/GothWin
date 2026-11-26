package com.winlator;

import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.FileInfo;
import com.winlator.core.FileUtils;
import com.winlator.core.StringUtils;
import com.winlator.core.WineUtils;
import com.winlator.win32.MSLink;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/** File manager variant that creates and immediately launches Gothic's direct-EXE shortcut. */
public class GothicContainerFileManagerFragment extends ContainerFileManagerFragment {
    private String selectedExecutablePath;

    public GothicContainerFileManagerFragment() {
        super();
    }

    public GothicContainerFileManagerFragment(int containerId) {
        super(containerId);
    }

    public GothicContainerFileManagerFragment(int containerId, String startPath) {
        super(containerId, startPath);
    }

    @Override
    protected boolean isExecutablePicker() {
        return true;
    }

    private static final java.util.List<String> ALLOWED_EXECUTABLES = java.util.Arrays.asList(
        "gothic.exe", "gothic2.exe", "gothicstarter.exe", "gothicstarter_mod.exe");

    private static boolean isAllowedExecutable(String name) {
        return ALLOWED_EXECUTABLES.contains(name.toLowerCase(Locale.ROOT));
    }

    @Override
    protected boolean isPickerFileVisible(FileInfo file) {
        MSLink.LinkInfo link = file.getLinkinfo();
        if (file.type != FileInfo.Type.FILE || (link != null && link.isDirectory)) return true;
        return isAllowedExecutable(file.name);
    }

    @Override
    protected void onFileClicked(FileInfo file) {
        MSLink.LinkInfo link = file.getLinkinfo();
        if (file.type != FileInfo.Type.FILE || (link != null && link.isDirectory)) {
            super.onFileClicked(file);
        } else if (isAllowedExecutable(file.name)) {
            createDesktopShortcut(file);
        } else {
            Toast.makeText(requireContext(), R.string.picker_select_exe, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected String getDesktopShortcutName(FileInfo exe) {
        selectedExecutablePath = exe.path;
        return "Gothic2";
    }

    @Override
    protected boolean createWindowsLinkForDesktopShortcut() {
        return false;
    }

    @Override
    protected boolean replaceExistingDesktopShortcut() {
        return true;
    }

    @Override
    protected void onDesktopShortcutCreated(File desktopShortcut) {
        if (!isAdded() || getContext() == null) return;

        Container container = new ContainerManager(requireContext()).getContainerById(getContainerId());
        if (container == null || selectedExecutablePath == null) {
            Toast.makeText(requireContext(), "Nie można odczytać wybranego pliku EXE", Toast.LENGTH_LONG).show();
            return;
        }

        String error = writeGothicShortcut(requireContext(), container, desktopShortcut, selectedExecutablePath);
        if (error != null) {
            Toast.makeText(requireContext(), error, Toast.LENGTH_LONG).show();
            return;
        }

        Toast.makeText(requireContext(), "Skrót Gothic II utworzony", Toast.LENGTH_SHORT).show();
        if (getActivity() instanceof MainActivity) ((MainActivity)getActivity()).showFragment(new GothicLauncherFragment());
    }

    /**
     * Zapisuje skrót Gothica (.desktop) wskazujący na podany plik EXE i zapamiętuje jego ścieżkę.
     * Zwraca null przy sukcesie albo komunikat błędu.
     */
    static String writeGothicShortcut(Context context, Container container, File desktopShortcut, String executablePath) {
        String executableDosPath = WineUtils.unixToDOSPath(executablePath, container);
        if (executableDosPath.isEmpty() || !executableDosPath.toLowerCase(Locale.ROOT).endsWith(".exe")) {
            return "Nieprawidłowa ścieżka do Gothic EXE";
        }

        String executableUnixPath = WineUtils.dosToUnixPath(executableDosPath, container);
        File executableDir = new File(executableUnixPath).getParentFile();
        if (executableUnixPath.isEmpty() || executableDir == null) {
            return "Nie można rozwiązać ścieżki do Gothic EXE";
        }

        ArrayList<String> entryLines = new ArrayList<>();
        for (String line : FileUtils.readLines(desktopShortcut, true)) {
            if (line.startsWith("Exec=") || line.startsWith("Path=") || line.startsWith("StartupWMClass=")) continue;
            entryLines.add(line);
        }
        entryLines.add("Exec=wine " + StringUtils.escapeDOSPath(executableDosPath));
        entryLines.add("Path=" + executableDir.getAbsolutePath());
        entryLines.add("StartupWMClass=gothic2.exe");
        if (!FileUtils.writeString(desktopShortcut, String.join("\n", entryLines) + "\n")) {
            return "Nie udało się zapisać skrótu Gothic";
        }

        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putString("gothic_exe_unix_path", executableUnixPath).apply();
        return null;
    }
}
