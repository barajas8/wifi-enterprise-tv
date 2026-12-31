/*
 * WiFi Enterprise TV
 * Conecta dispositivos Android TV a redes WPA/WPA2-Enterprise (802.1X).
 * Licencia MIT: consulta el archivo LICENSE.
 */
package io.github.wifienterprisetv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Selector de archivos propio: muchos Android TV no traen el del sistema. */
final class FileBrowser {
    interface Callback {
        void onFile(File file);
    }

    private static final int MAX_BYTES = 1024 * 1024;

    private final Activity activity;
    private final int title;
    private final String[] extensions;
    private final Callback callback;
    private final List<File> roots;

    FileBrowser(Activity activity, int title, String[] extensions, Callback callback) {
        this.activity = activity;
        this.title = title;
        this.extensions = extensions;
        this.callback = callback;
        this.roots = findRoots(activity);
    }

    void show() {
        if (roots.size() == 1) open(roots.get(0));
        else choose(null, roots, activity.getString(title));
    }

    private void open(File dir) {
        List<File> entries = new ArrayList<File>();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (!f.getName().startsWith(".") && (f.isDirectory() || matches(f.getName(), extensions))) {
                    entries.add(f);
                }
            }
        }
        File[] sorted = entries.toArray(new File[0]);
        Arrays.sort(sorted, new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        choose(dir, Arrays.asList(sorted), dir.getPath());
    }

    private void choose(final File dir, final List<File> entries, String heading) {
        final boolean hasUp = dir != null && (roots.size() > 1 || !roots.contains(dir));
        List<String> labels = new ArrayList<String>();
        if (hasUp) labels.add(activity.getString(R.string.browser_up));
        for (File f : entries) {
            labels.add(dir == null ? f.getPath() : f.isDirectory() ? f.getName() + "/" : f.getName());
        }
        AlertDialog.Builder b = new AlertDialog.Builder(activity)
                .setTitle(heading)
                .setNegativeButton(android.R.string.cancel, null);
        if (labels.isEmpty()) {
            b.setMessage(activity.getString(R.string.browser_empty, join(extensions)));
        } else {
            b.setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) {
                    if (hasUp && which == 0) {
                        if (roots.contains(dir)) show();
                        else open(dir.getParentFile());
                        return;
                    }
                    File f = entries.get(hasUp ? which - 1 : which);
                    if (f.isDirectory()) open(f);
                    else callback.onFile(f);
                }
            });
        }
        b.show();
    }

    static boolean matches(String name, String[] extensions) {
        String lower = name.toLowerCase(Locale.ROOT);
        for (String e : extensions) {
            if (lower.endsWith(e)) return true;
        }
        return false;
    }

    static String join(String[] parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) sb.append(sb.length() == 0 ? "" : ", ").append(p);
        return sb.toString();
    }

    static byte[] read(File file) throws IOException {
        InputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("file too large");
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    /** Almacenamiento interno más los pendrives y tarjetas montados. */
    private static List<File> findRoots(Context context) {
        Set<File> found = new LinkedHashSet<File>();
        found.add(Environment.getExternalStorageDirectory());
        for (File f : context.getExternalFilesDirs(null)) {
            if (f == null) continue;
            int cut = f.getPath().indexOf("/Android/data/");
            if (cut > 0) found.add(new File(f.getPath().substring(0, cut)));
        }
        if (Build.VERSION.SDK_INT >= 24) {
            StorageManager sm = (StorageManager) context.getSystemService(Context.STORAGE_SERVICE);
            for (StorageVolume v : sm.getStorageVolumes()) {
                try {
                    // getPath() no es pública hasta Android 11, pero existe en todas las versiones.
                    Object path = StorageVolume.class.getMethod("getPath").invoke(v);
                    if (path != null) found.add(new File(path.toString()));
                } catch (ReflectiveOperationException e) {
                    // Sin esa ruta siguen disponibles las ubicaciones anteriores.
                }
            }
        }
        List<File> readable = new ArrayList<File>();
        for (File f : found) if (f.canRead()) readable.add(f);
        if (readable.isEmpty()) readable.add(Environment.getExternalStorageDirectory());
        return readable;
    }
}
