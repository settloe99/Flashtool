package org.flashtool.gui.tools;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;

import org.flashtool.flashsystem.SeusSinTool;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class DecryptJob extends Job {

    private Vector files;

    public DecryptJob(String name) {
        super(name);
    }

    public void setFiles(Vector files) {
        this.files = files;
    }

    @Override
    protected IStatus run(IProgressMonitor monitor) {

        try {

            if (files == null || files.isEmpty()) {

                throw new IOException(
                    "No firmware files selected."
                );
            }

            List<Path> sources = new ArrayList<>();

            Path parent = null;

            for (Object selected : files) {

                Path source = ((File) selected).toPath()
                    .toAbsolutePath().normalize();

                Path directory =
                    source.getParent().toRealPath();

                if (parent == null) {

                    parent = directory;

                } else if (!parent.equals(directory)) {

                    throw new IOException(
                        "All filesets must be selected "
                            + "from the same directory."
                    );
                }

                sources.add(source);
            }

            if (monitor.isCanceled()) {
                return Status.CANCEL_STATUS;
            }

            Path destination =
                SeusSinTool.decryptAndExtract(
                    sources,
                    parent.resolve("decrypted")
                );

            log.info(
                "Decryption finished: " + destination
            );

            return Status.OK_STATUS;

        } catch (Exception ex) {

            log.error(
                "Firmware extraction failed.", ex
            );

            return Status.CANCEL_STATUS;
        }
    }
}