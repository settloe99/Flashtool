package org.flashtool.util;

import java.io.File;
import java.io.PrintWriter;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.apache.commons.io.IOUtils;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Shell;
import org.flashtool.flashsystem.Bundle;
import org.flashtool.flashsystem.BundleEntry;
import org.flashtool.flashsystem.BundleMetaData;
import org.flashtool.flashsystem.SeusSinTool;
import org.flashtool.gui.tools.WidgetTask;
import org.flashtool.system.DeviceEntry;
import org.flashtool.system.Devices;
import org.flashtool.system.OS;
import org.flashtool.system.ProcessBuilderWrapper;
import org.flashtool.system.TextFile;
import org.flashtool.system.XMLFwInfo;
import org.jdom2.JDOMException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class XperiFirm {

	static Shell _parent;

	public static void run(Shell parent) throws IOException,JDOMException {
			_parent = parent;

            File executable = new File(
                OS.getPathXperiFirm()
            );

            if (!java.nio.file.Files.isRegularFile(
                    executable.toPath(),
                    java.nio.file.LinkOption.NOFOLLOW_LINKS)) {

                throw new IOException(
                    "XperiFirm is not installed at "
                    + executable.getAbsolutePath()
                    + ". Automatic downloading is disabled "
                    + "for security reasons."
                );
            }

            if (!OS.getName().equals("windows")) {

                File wrapper = new File(
                    OS.getPathXperiFirmWrapper()
                );

                if (!java.nio.file.Files.isRegularFile(
                        wrapper.toPath(),
                        java.nio.file.LinkOption.NOFOLLOW_LINKS)
                        || !wrapper.canRead()) {

                    throw new IOException(
                        "XperiFirm launcher script is missing "
                        + "or unreadable: "
                        + wrapper.getAbsolutePath()
                    );
                }
            }

            String confirmation = WidgetTask.openYESNOBox(
                parent,
                "Automatic XperiFirm updates are disabled.\n\n"
                + "Only continue if you have independently "
                + "obtained and verified this executable:\n\n"
                + executable.getAbsolutePath()
                + "\n\nLaunch XperiFirm?"
            );

            if (!Integer.toString(SWT.YES).equals(confirmation)) {

                log.info("XperiFirm launch canceled.");

                return;
            }

            log.info(
                "Launching locally installed XperiFirm."
            );

			ProcessBuilderWrapper command=null;
			try {
				List<String> cmdargs = new ArrayList<String>();
				if (OS.getName().equals("windows")) {
					cmdargs.add(OS.getPathXperiFirm());
					cmdargs.add("-o");
					cmdargs.add("\""+OS.getFolderFirmwaresDownloaded()+"\"");
				}
				else {
					cmdargs.add("sh");
					cmdargs.add(OS.getPathXperiFirmWrapper());
					cmdargs.add(OS.getPathXperiFirm());
					cmdargs.add(OS.getFolderFirmwaresDownloaded());
				}
				command = new ProcessBuilderWrapper(cmdargs);
			}
			catch (Exception e) {
				log.warn(command.getStdOut()+" / "+command.getStdErr());
			}
			String[] downloaded = new File(OS.getFolderFirmwaresDownloaded()).list();
			for (int i = 0; i<downloaded.length;i++) {
				log.info(downloaded[i]);
				File bundled = new File(OS.getFolderFirmwaresDownloaded()+File.separator+downloaded[i]+File.separator+"bundled");
				if (bundled.exists()) continue;
				File fwinfo = new File(OS.getFolderFirmwaresDownloaded()+File.separator+downloaded[i]+File.separator+"fwinfo.xml");
				if (fwinfo.exists()) {
					XMLFwInfo info = null;
					try {
						info = new XMLFwInfo(fwinfo);
					} catch (Exception e) {}
					if (info!=null) {
						log.info("Creating bundle for "+info.getProduct()+" "+info.getOperator()+" "+info.getVersion());
						try {
							info.setOperator(info.getOperator().replaceAll("/", "-"));
							createBundle(OS.getFolderFirmwaresDownloaded()+File.separator+downloaded[i],info);
						} catch (Exception e) {
							log.error(e.getMessage());
						}
					}
				}
			}
	}

	public static void createBundle(String sourcefolder,XMLFwInfo info) throws Exception {
		BundleMetaData meta = new BundleMetaData();
		meta.clear();
		File srcdir = new File(sourcefolder);
        File[] chld = srcdir.listFiles();

        if (chld == null) {

            throw new IOException(
                "Unable to read firmware download directory."
            );
        }

        List<java.nio.file.Path> filesets =
            new ArrayList<>();

        for (File child : chld) {

            if (child.getName().toUpperCase(
                    java.util.Locale.ROOT
                ).startsWith("FILE")) {

                filesets.add(child.toPath());
            }
        }

        java.nio.file.Path prepared;

        if (filesets.isEmpty()) {

            prepared =
                SeusSinTool.prepareDownloadedDirectory(
                    srcdir.toPath()
                );

        } else {

            prepared = SeusSinTool.decryptAndExtract(
                filesets,
                srcdir.toPath().resolve("decrypted")
            );
        }

        srcdir = prepared.toFile();
        chld = srcdir.listFiles();

        if (chld == null) {

            throw new IOException(
                "Unable to read prepared firmware directory."
            );
        }

        String updatexml = "";

        for (int i = 0; i < chld.length; i++) {
            if (chld[i].getName().toUpperCase().endsWith("FSC") || chld[i].getName().toUpperCase().endsWith("SIN") || (chld[i].getName().toUpperCase().endsWith("TA") && !chld[i].getName().toUpperCase().contains("SIMLOCK")) || (chld[i].getName().toUpperCase().endsWith("XML") && (!chld[i].getName().toUpperCase().contains("UPDATE") && !chld[i].getName().toUpperCase().contains("FWINFO")))) {
				meta.process(new BundleEntry(chld[i]));
			}
			if (chld[i].getName().equalsIgnoreCase("update.xml")) {
				updatexml=chld[i].getAbsolutePath();
			}
		}
		File srcbootdir = new File(srcdir.getAbsolutePath()+File.separator+"boot");
		if (srcbootdir.exists()) {
			chld = srcbootdir.listFiles();
			for(int i = 0; i < chld.length; i++) {
				if (chld[i].getName().toUpperCase().endsWith("XML")) {
					meta.process(new BundleEntry(chld[i]));
				}
			}
		}

		File srcpartdir = new File(srcdir.getAbsolutePath()+File.separator+"partition");
		if (srcpartdir.exists()) {
			chld = srcpartdir.listFiles();
			for(int i = 0; i < chld.length; i++) {
				if (chld[i].getName().toUpperCase().endsWith("XML")) {
					meta.process(new BundleEntry(chld[i]));
				}
			}
		}

		Bundle b = new Bundle();
		b.setMeta(meta);
		b.setNoErase(updatexml);
		b.setDevice(info.getModel());
		b.setVersion(info.getVersion());
		b.setBranding(info.getOperator());
		b.setCDA(info.getCDA());
		b.setRevision(info.getRevision());
		b.setCmd25("false");
		if (!b.hasFsc()) {
			DeviceEntry dev = Devices.getDeviceFromVariant(info.getModel());
			if (dev!=null) {
                String fscpath = dev.getFlashScript(info.getVersion(),info.getModel());
                File fsc = new File(fscpath);
                if (fsc.exists()) {
                    String result = WidgetTask.openYESNOBox(_parent, "A FSC script is found : "+fsc.getName()+". Do you want to add it ?");
                    if (Integer.parseInt(result)==SWT.YES) {
                        b.setFsc(fsc);
                    }
                }
			}
		}
		b.createFTF();
		TextFile tf = new TextFile(sourcefolder+File.separator+"bundled","ISO8859-15");
		tf.open(true);
		tf.close();
	}

}