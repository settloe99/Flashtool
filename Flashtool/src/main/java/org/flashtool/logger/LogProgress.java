package org.flashtool.logger;

import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.ProgressBar;
import org.flashtool.system.GlobalState;

public class LogProgress {

    // All GUI state below is accessed on the SWT display thread.
    static ProgressBar _bar;
    private static ProgressListener progressListener;
    private static boolean progressActive = false;
    private static long progressRevision = 0;

    static long maxstepsconsole = 0;
    static long currentstepconsole = 0;

    /** Called on the SWT thread when progress starts, advances or resets. */
    public interface ProgressListener {
        void onProgressChanged(boolean active, int percent);
    }

    public static void registerProgressBar(ProgressBar progressBar) {
        _bar = progressBar;
    }

    public static ProgressBar getProgressBar() {
        return _bar;
    }

    public static void registerProgressListener(ProgressListener listener) {
        progressListener = listener;
    }

    public static void initProgress(final long max) {
        // Avoid overflow for operations reporting very large progress counts.
        initProgress((int) Math.min(Integer.MAX_VALUE, Math.max(0L, max)));
    }

    public static void initProgress(final int max) {
        if (!GlobalState.isGUI()) {
            maxstepsconsole = Math.max(0, max);
            currentstepconsole = 0;
            return;
        }

        runOnUiThread(() -> {
            if (_bar == null || _bar.isDisposed()) return;
            _bar.setMinimum(0);
            _bar.setMaximum(Math.max(1, max));
            _bar.setSelection(0);
            // Existing callers use initProgress(0) to reset and hide progress.
            progressActive = max > 0;
            progressRevision++;
            notifyProgress();
        });
    }

    public static void updateProgress() {
        if (GlobalState.isGUI()) {
            runOnUiThread(() -> {
                if (_bar == null || _bar.isDisposed()) return;
                _bar.setSelection(Math.min(_bar.getMaximum(), _bar.getSelection() + 1));
                progressRevision++;
                notifyProgress();
            });
        } else {
            currentstepconsole++;
            printConsoleProgress();
        }
        MyLogger.lastaction = "progress";
    }

    public static void updateProgressValue(final int value) {
        if (GlobalState.isGUI()) {
            runOnUiThread(() -> {
                if (_bar == null || _bar.isDisposed()) return;
                _bar.setSelection(Math.max(0, Math.min(_bar.getMaximum(), value)));
                progressRevision++;
                notifyProgress();
            });
        } else {
            currentstepconsole = value;
            printConsoleProgress();
        }
        MyLogger.lastaction = "progress";
    }

    private static void notifyProgress() {
        if (_bar == null || _bar.isDisposed()) return;
        int maximum = Math.max(1, _bar.getMaximum());
        int percentage = (int) Math.round(100.0 * _bar.getSelection() / maximum);
        if (progressListener != null) {
            progressListener.onProgressChanged(progressActive, Math.max(0, Math.min(100, percentage)));
        }

        // Some jobs do not call initProgress(0) on completion. Hide the
        // overlay shortly after 100%, unless another update/reset intervenes.
        if (progressActive && _bar.getSelection() >= maximum) {
            final long revisionAtCompletion = progressRevision;
            Display.getDefault().timerExec(1000, () -> {
                if (revisionAtCompletion != progressRevision || !progressActive) return;
                if (_bar == null || _bar.isDisposed()) return;
                progressActive = false;
                if (progressListener != null) progressListener.onProgressChanged(false, 100);
            });
        }
    }

    private static void runOnUiThread(Runnable action) {
        Display display = Display.getDefault();
        if (display.isDisposed()) return;
        if (display.getThread() == Thread.currentThread()) {
            action.run();
        } else {
            display.syncExec(() -> {
                if (!display.isDisposed()) action.run();
            });
        }
    }

    private static void printConsoleProgress() {
        if (maxstepsconsole <= 0) return;
        printProgBar((int) (100.0 * currentstepconsole / maxstepsconsole));
    }

    public static void printProgBar(long percent) {
        if (percent > 100) return;
        StringBuilder text = new StringBuilder("[");
        for (int i = 0; i < 50; i++) {
            if (i < (percent / 2)) text.append('=');
            else if (i == (percent / 2)) text.append('>');
            else text.append(' ');
        }
        text.append("]   ").append(percent).append("%     ");
        System.out.print("\r" + text);
    }
}
