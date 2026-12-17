package org.flashtool.gui.tools;


import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.jobs.JobChangeAdapter;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import java.util.concurrent.atomic.AtomicReference;
import org.flashtool.flashsystem.LegacyFirmwareRecoveryWorkspace;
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

    private final AtomicReference<LegacyFirmwareRecoveryWorkspace>
        pendingRecovery = new AtomicReference<>();
	boolean canceled = false;
	Shell _shell;

    public FlashJob(String name) {

        super(name);

        addJobChangeListener(new JobChangeAdapter() {

            @Override
            public void done(IJobChangeEvent event) {

                LegacyFirmwareRecoveryWorkspace unused =
                    pendingRecovery.getAndSet(null);

                if (unused != null) {

                    try {

                        unused.close();

                    } catch (Exception ex) {

                        log.error(
                            "Unable to clean unused recovery workspace",
                            ex
                        );
                    }
                }
            }
        });
    }

    public void setLegacyRecovery(
            LegacyFirmwareRecoveryWorkspace recovery) {

        if (!pendingRecovery.compareAndSet(
                null,
                java.util.Objects.requireNonNull(recovery))) {

            throw new IllegalStateException(
                "Recovery workspace already assigned."
            );
        }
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

        LegacyFirmwareRecoveryWorkspace legacyRecovery =
            pendingRecovery.getAndSet(null);

        boolean bundleOpened = false;

        IStatus outcome = Status.CANCEL_STATUS;

        flash = null;

        try {

            if (monitor.isCanceled()) {
                return Status.CANCEL_STATUS;
            }

            if (legacyRecovery != null || _bundle.open()) {

                bundleOpened = legacyRecovery == null;

                if (legacyRecovery != null) {

                    legacyRecovery.verify();

                    log.info(
                        "Authorised recovery workspace verified."
                    );
                }

                log.info(
                    "Please connect your device into flashmode."
                );

                String result = (String)
                    WidgetTask.openWaitDeviceForFlashmode(_shell);

                if ("OK".equals(result)
                        && !monitor.isCanceled()) {

                    flash = legacyRecovery != null
                        ? legacyRecovery.createFlasher(_shell)
                        : FlasherFactory.getFlasher(
                            _bundle, _shell
                        );

                    if (flash.open()) {

                        if (!monitor.isCanceled()) {

                            flash.flash();

                            outcome = Status.OK_STATUS;

                        } else {

                            log.info("Flash canceled before writing.");
                        }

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

                    if (legacyRecovery != null) {

                        legacyRecovery.close();

                        log.info("Recovery workspace cleaned.");

                    } else if (bundleOpened) {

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