package org.flashtool.gui;

import lombok.extern.slf4j.Slf4j;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;

import org.flashtool.gui.tools.SearchJob;
import org.flashtool.system.DeviceChangedListener;

@Slf4j
public class WaitDeviceForFlashmode extends Dialog {

    protected Object result;
    protected Shell shlWaitForFlashmode;
    protected SearchJob job;

    public WaitDeviceForFlashmode(Shell parent, int style) {
        super(parent, style);
        setText("Wait for Flashmode");
    }

    public Object open() {

        result = "Canceled";

        createContents();

        Display display = getParent().getDisplay();

        job = new SearchJob("Search Flashmode Job");

        shlWaitForFlashmode.addListener(SWT.Close, event -> {
            result = "Canceled";
            job.stopSearch();
        });

        DeviceChangedListener.disableDetection();

        try {

            shlWaitForFlashmode.open();
            shlWaitForFlashmode.layout();

            job.schedule();

            display.timerExec(250, new Runnable() {

                @Override
                public void run() {

                    if (shlWaitForFlashmode.isDisposed()) {
                        return;
                    }

                    IStatus completed = job.getResult();

                    if (completed != null
                            && job.getState() == Job.NONE) {

                        result = completed.isOK()
                            ? "OK"
                            : "Canceled";

                        if (completed.isOK()) {
                            log.info("Flashmode device detected");
                        }

                        shlWaitForFlashmode.dispose();

                    } else {

                        display.timerExec(250, this);
                    }
                }
            });

            while (!shlWaitForFlashmode.isDisposed()) {

                if (!display.readAndDispatch()) {
                    display.sleep();
                }
            }

            return result;

        } finally {

            if (!"OK".equals(result)) {

                job.stopSearch();

                DeviceChangedListener.enableDetection();
            }

            if (!shlWaitForFlashmode.isDisposed()) {
                shlWaitForFlashmode.dispose();
            }
        }
    }

    private void createContents() {

        shlWaitForFlashmode =
            new Shell(getParent(), getStyle());

        shlWaitForFlashmode.setText(
            "Connect Xperia in Flashmode"
        );

        GridLayout layout = new GridLayout(1, false);

        layout.marginWidth = 24;
        layout.marginHeight = 20;
        layout.verticalSpacing = 10;

        shlWaitForFlashmode.setLayout(layout);

        FontData[] headingData =
            shlWaitForFlashmode.getFont().getFontData();

        for (FontData data : headingData) {
            data.setStyle(data.getStyle() | SWT.BOLD);
        }

        Font sectionFont = new Font(
            shlWaitForFlashmode.getDisplay(),
            headingData
        );

        FontData[] titleData =
            shlWaitForFlashmode.getFont().getFontData();

        for (FontData data : titleData) {
            data.setStyle(data.getStyle() | SWT.BOLD);
            data.setHeight(data.getHeight() + 3);
        }

        Font titleFont = new Font(
            shlWaitForFlashmode.getDisplay(),
            titleData
        );

        shlWaitForFlashmode.addListener(
            SWT.Dispose,
            event -> {
                titleFont.dispose();
                sectionFont.dispose();
            }
        );

        Label title = new Label(
            shlWaitForFlashmode, SWT.NONE
        );

        title.setText("Connect your Xperia");
        title.setFont(titleFont);

        addText("Status: Waiting for a Flashmode device...");

        addSeparator();

        Label manualTitle = new Label(
            shlWaitForFlashmode, SWT.NONE
        );

        manualTitle.setText("Connect manually");
        manualTitle.setFont(sectionFont);

        addText(
            "1. Disconnect USB and turn off the phone.\n"
            + "2. Hold the Volume Down button while connecting USB.\n"
            + "3. Release when the notification LED turns green."
        );

        addSeparator();

        Label olderTitle = new Label(
            shlWaitForFlashmode, SWT.NONE
        );

        olderTitle.setText("Older Xperia models");
        olderTitle.setFont(sectionFont);

        addText(
            "Some 2011 Xperia models, including the Xperia Neo V, "
            + "use the physical Back button instead of Volume Down."
        );

        addText(
            "The dialog will close automatically when "
            + "a Flashmode device is detected."
        );

        addSeparator();

        Button cancel = new Button(
            shlWaitForFlashmode, SWT.PUSH
        );

        cancel.setText("Cancel");

        GridData cancelData = new GridData(
            SWT.END, SWT.CENTER, true, false
        );

        cancelData.widthHint = 90;

        cancel.setLayoutData(cancelData);

        cancel.addListener(
            SWT.Selection,
            event -> shlWaitForFlashmode.close()
        );

        shlWaitForFlashmode.pack();

        shlWaitForFlashmode.setMinimumSize(
            shlWaitForFlashmode.getSize()
        );
    }

    private void addText(String text) {

        Label label = new Label(
            shlWaitForFlashmode, SWT.WRAP
        );

        label.setText(text);

        GridData data = new GridData(
            SWT.FILL, SWT.CENTER, true, false
        );

        data.widthHint = 460;

        label.setLayoutData(data);
    }

    private void addSeparator() {

        Label separator = new Label(
            shlWaitForFlashmode,
            SWT.SEPARATOR | SWT.HORIZONTAL
        );

        separator.setLayoutData(
            new GridData(
                SWT.FILL, SWT.CENTER, true, false
            )
        );
    }
}