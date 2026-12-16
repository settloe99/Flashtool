package org.flashtool.gui.tools;


import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.widgets.Shell;
import org.flashtool.flashsystem.Bundle;
import org.flashtool.flashsystem.Flasher;
import org.flashtool.flashsystem.FlasherFactory;
import org.flashtool.gui.TARestore;
import org.flashtool.system.DeviceChangedListener;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class FlashJob extends Job {

	Flasher flash = null;
	Bundle _bundle;
	boolean canceled = false;
	Shell _shell;

	public FlashJob(String name) {
		super(name);
	}

	public void setBundle(Bundle b) {
		_bundle = b;
	}

	public void setShell(Shell shell) {
		_shell = shell;
	}

	public Flasher getFlasher() {
		return flash;
	}

    @Override
    protected IStatus run(IProgressMonitor monitor) {

        boolean bundleOpened = false;

        IStatus outcome = Status.CANCEL_STATUS;

        flash = null;

        try {

            if (_bundle.open()) {

                bundleOpened = true;

                log.info(
                    "Please connect your device into flashmode."
                );

                String result = (String)
                    WidgetTask.openWaitDeviceForFlashmode(_shell);

                if ("OK".equals(result)) {

                    flash = FlasherFactory.getFlasher(
                        _bundle, _shell
                    );

                    if (flash.open()) {

                        flash.flash();

                        outcome = Status.OK_STATUS;

                    } else {

                        log.error(
                            "Unable to establish a flashing "
                            + "connection. Operation aborted."
                        );
                    }

                } else {

                    log.info("Flash canceled");
                }

            } else {

                log.error(
                    "Cannot open bundle. "
                    + "Flash operation canceled."
                );
            }

        } catch (Exception e) {

            log.error("Flash operation failed", e);

            outcome = Status.CANCEL_STATUS;

        } finally {

            try {

                if (flash != null) {
                    flash.abortConnection();
                }

            } catch (Exception e) {

                log.error(
                    "Unable to release USB connection", e
                );

                outcome = Status.CANCEL_STATUS;

            } finally {

                try {

                    if (bundleOpened) {
                        _bundle.close();
                    }

                } catch (Exception e) {

                    log.error(
                        "Unable to close firmware bundle", e
                    );

                    outcome = Status.CANCEL_STATUS;

                } finally {

                    DeviceChangedListener.enableDetection();
                }
            }
        }

        return outcome;
    }
}