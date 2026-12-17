package org.flashtool.gui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FormLayout;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.layout.FormData;
import org.eclipse.swt.layout.FormAttachment;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.flashtool.flashsystem.Bundle;
import org.flashtool.flashsystem.LegacyFirmwareRecoveryWorkspace;
import org.eclipse.jface.dialogs.MessageDialog;
import org.flashtool.flashsystem.Category;
import org.flashtool.gui.models.ContentContentProvider;
import org.flashtool.gui.models.ContentLabelProvider;
import org.flashtool.gui.models.Firmware;
import org.flashtool.gui.models.MyTreeContentProvider;
import org.flashtool.gui.models.MyTreeLabelProvider;
import org.flashtool.gui.models.TreeDeviceCustomizationRelease;
import org.flashtool.gui.models.TreeDevices;
import org.flashtool.gui.tools.WidgetTask;
import org.flashtool.system.DeviceEntry;
import org.flashtool.system.GlobalConfig;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.swt.widgets.Table;

import java.util.Iterator;

import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.MessageBox;
import lombok.extern.slf4j.Slf4j;

import org.flashtool.flashsystem.FirmwareInspectionService;
import org.flashtool.flashsystem.FirmwareBuildProperties;

@Slf4j
public class FTFSelector extends Dialog {

	protected Bundle result;
    private boolean flashConfirmed;
    private LegacyFirmwareRecoveryWorkspace authorisedRecovery;
	protected Shell shlFirmwareSelector;
	private boolean simulate = false;
	private int maxbuffer = 0;
	private Text textSourceFolder;
	private Button btnSourcefolder;
	private Composite compositeSearch;
	private Composite compositeSettings;
	private Button btnCheckSimulate;
	private Button btnCheckFinal;
	private Label lblUSBBuffer;
	private Combo comboUSBBuffer;
	private Text textFilter;
	private Label lblFirmwares;
    private Button btnLegacyFirmware;
	private Table tableContent;
	private TableViewer tableViewerContent;
	private Button btnCancel;
	private Button btnFlash;
	private TreeDevices firms=null;
	private TreeViewer treeViewerFirmwares;
	private Tree treeFirmwares;
	private Firmware currentfirm=null;
	private Composite compositeWipeContent;
	private Composite compositeWipeTA;
	private Composite compositeExcludeContent;
	private Composite compositeExcludeTA;
	private Button btnFilter;
	private FormData fd_compositeExclude;

	public FTFSelector(Shell parent, int style) {
		super(parent, style);
		setText("Firmware selector");
	}

	public Object open(String pathname, String ftfname) {

        flashConfirmed = false;
        authorisedRecovery = null;
        result = null;
        currentfirm = null;

		createContents();

		btnFlash = new Button(shlFirmwareSelector, SWT.NONE);
		FormData fd_btnFlash = new FormData();

		fd_btnFlash.bottom = new FormAttachment(100, -10);
		btnFlash.setLayoutData(fd_btnFlash);
		btnFlash.setText("Flash");

		btnCancel = new Button(shlFirmwareSelector, SWT.NONE);
		FormData fd_btnCancel = new FormData();
		fd_btnCancel.right = new FormAttachment(100, -10);
		fd_btnCancel.bottom = new FormAttachment(100, -10);
		fd_btnFlash.right = new FormAttachment(btnCancel, -6);
		btnCancel.setLayoutData(fd_btnCancel);
		btnCancel.setText("Cancel");

		feedContent(pathname, ftfname);
		setProviders();
		setListeners();
		updateContent(true);

		shlFirmwareSelector.open();
		shlFirmwareSelector.layout();
		Display display = getParent().getDisplay();
		while (!shlFirmwareSelector.isDisposed()) {
			if (!display.readAndDispatch()) {
				display.sleep();
			}
		}
        if (flashConfirmed && authorisedRecovery != null) {
            return authorisedRecovery;
        }

		if (result!=null) {
			result.setSimulate(simulate);
			result.setMaxBuffer(maxbuffer);
		}
		return flashConfirmed ? result : null;
    }

	private void createContents() {

		// Creation du Shell
		shlFirmwareSelector = new Shell(getParent(), getStyle());
		shlFirmwareSelector.setSize(714, 520);
		shlFirmwareSelector.setText("Firmware Selector");
		shlFirmwareSelector.setLayout(new FormLayout());

		// Search bar
		compositeSearch = new Composite(shlFirmwareSelector, SWT.NONE);
		FormData fd_compositeSearch = new FormData();
		fd_compositeSearch.left = new FormAttachment(0, 10);
		fd_compositeSearch.right = new FormAttachment(100, -10);
		fd_compositeSearch.top = new FormAttachment(0, 10);
		fd_compositeSearch.bottom = new FormAttachment(0, 50);
		compositeSearch.setLayoutData(fd_compositeSearch);
		compositeSearch.setLayout(new GridLayout(3, false));

		Label lblSourceFolder = new Label(compositeSearch, SWT.NONE);
		lblSourceFolder.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false, 1, 1));
		lblSourceFolder.setText("Source folder : ");

		textSourceFolder = new Text(compositeSearch, SWT.BORDER);
		textSourceFolder.setEditable(false);
		GridData gd_textSourceFolder = new GridData(SWT.FILL, SWT.CENTER, false, false, 1, 1);
		gd_textSourceFolder.widthHint = 517;
		textSourceFolder.setLayoutData(gd_textSourceFolder);

		btnSourcefolder = new Button(compositeSearch, SWT.NONE);
		btnSourcefolder.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false, 1, 1));
		btnSourcefolder.setText(" ... ");

		// Settings bar
		compositeSettings = new Composite(shlFirmwareSelector, SWT.NONE);
		FormData fd_compositeSettings = new FormData();
		fd_compositeSettings.right = new FormAttachment(100, -197);
		fd_compositeSettings.top = new FormAttachment(0, 430);
		fd_compositeSettings.left = new FormAttachment(0, 10);
		fd_compositeSettings.bottom = new FormAttachment(100, -10);
		compositeSettings.setLayoutData(fd_compositeSettings);
		compositeSettings.setLayout(new GridLayout(6, false));


		btnCheckSimulate = new Button(compositeSettings, SWT.CHECK);
		btnCheckSimulate.setText("Simulate");
		new Label(compositeSettings, SWT.NONE);

		btnCheckFinal = new Button(compositeSettings, SWT.CHECK);
		btnCheckFinal.setText("Disable final verification");
		new Label(compositeSettings, SWT.NONE);

		lblUSBBuffer = new Label(compositeSettings, SWT.NONE);
		lblUSBBuffer.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false, 1, 1));
		lblUSBBuffer.setText("USB buffer");

		comboUSBBuffer = new Combo(compositeSettings, SWT.READ_ONLY);
		comboUSBBuffer.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false, 1, 1));

		Composite compositeFirmwares = new Composite(shlFirmwareSelector, SWT.NONE);
		compositeFirmwares.setLayout(new GridLayout(1, false));
		FormData fd_compositeFirmwares = new FormData();
		fd_compositeFirmwares.bottom = new FormAttachment(compositeSettings, -6);
		fd_compositeFirmwares.left = new FormAttachment(0, 10);
		compositeFirmwares.setLayoutData(fd_compositeFirmwares);

		Composite compositeFilter = new Composite(shlFirmwareSelector, SWT.NONE);
		fd_compositeFirmwares.top = new FormAttachment(compositeFilter, 6);

		lblFirmwares = new Label(compositeFirmwares, SWT.NONE);
		lblFirmwares.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false, 1, 1));
		lblFirmwares.setText("Firmwares");

		treeViewerFirmwares = new TreeViewer(compositeFirmwares, SWT.BORDER);
		treeFirmwares = treeViewerFirmwares.getTree();
		GridData gd_treeFirmwares = new GridData(SWT.FILL, SWT.FILL, true, true, 1, 1);
		gd_treeFirmwares.widthHint = 118;

        treeFirmwares.setLayoutData(gd_treeFirmwares);

        btnLegacyFirmware = new Button(
            compositeFirmwares, SWT.PUSH
        );

        btnLegacyFirmware.setLayoutData(
            new GridData(SWT.FILL, SWT.CENTER, true, false)
        );

        btnLegacyFirmware.setText("Unresolved firmware (0)");
        btnLegacyFirmware.setEnabled(false);

        btnLegacyFirmware.addSelectionListener(
            new SelectionAdapter() {

                @Override
                public void widgetSelected(SelectionEvent e) {
                    inspectLegacyFirmware();
                }
            }
        );

		compositeFilter.setLayout(new GridLayout(3, false));
		FormData fd_compositeFilter = new FormData();
		fd_compositeFilter.top = new FormAttachment(compositeSearch, 6);
		fd_compositeFilter.right = new FormAttachment(100, -182);
		fd_compositeFilter.left = new FormAttachment(0, 182);
		compositeFilter.setLayoutData(fd_compositeFilter);

		Label lblFilter = new Label(compositeFilter, SWT.NONE);
		lblFilter.setText("Device filter : ");

		textFilter = new Text(compositeFilter, SWT.BORDER);
		textFilter.setEditable(false);
		textFilter.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 1, 1));

		btnFilter = new Button(compositeFilter, SWT.NONE);
		btnFilter.setText("Clear filter");

		Composite compositeContent = new Composite(shlFirmwareSelector, SWT.NONE);
		fd_compositeFirmwares.right = new FormAttachment(compositeContent, -6);
		compositeContent.setLayout(new GridLayout(1, false));
		FormData fd_compositeContent = new FormData();
		fd_compositeContent.bottom = new FormAttachment(compositeSettings, -6);
		fd_compositeContent.top = new FormAttachment(compositeFilter, 6);
		fd_compositeContent.left = new FormAttachment(0, 225);
		compositeContent.setLayoutData(fd_compositeContent);

		Label lblContent = new Label(compositeContent, SWT.NONE);
		lblContent.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false, 1, 1));
		lblContent.setText("Content");

		tableViewerContent = new TableViewer(compositeContent, SWT.BORDER | SWT.FULL_SELECTION);
		tableContent = tableViewerContent.getTable();
		tableContent.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 1, 1));

		Composite compositeWipe = new Composite(shlFirmwareSelector, SWT.NONE);
		fd_compositeContent.right = new FormAttachment(compositeWipe, -6);
		compositeWipe.setLayout(new GridLayout(1, false));
		FormData fd_compositeWipe = new FormData();
		fd_compositeWipe.bottom = new FormAttachment(compositeSettings, -6);
		fd_compositeWipe.top = new FormAttachment(compositeFilter, 6);
		fd_compositeWipe.left = new FormAttachment(0, 401);
		compositeWipe.setLayoutData(fd_compositeWipe);

		Label lblWipe = new Label(compositeWipe, SWT.NONE);
		lblWipe.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false, 1, 1));
		lblWipe.setText("Wipe");

		Composite compositeExclude = new Composite(shlFirmwareSelector, SWT.NONE);
		fd_compositeWipe.right = new FormAttachment(compositeExclude, -6);

		Label lblNewLabel = new Label(compositeWipe, SWT.NONE);
		lblNewLabel.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, false, false, 1, 1));
		lblNewLabel.setText("Sin");

		ScrolledComposite scrolledCompositeWipe = new ScrolledComposite(compositeWipe, SWT.BORDER | SWT.H_SCROLL | SWT.V_SCROLL);
		GridData gd_scrolledCompositeWipe = new GridData(SWT.FILL, SWT.FILL, true, false, 1, 1);
		gd_scrolledCompositeWipe.heightHint = 100;
		scrolledCompositeWipe.setLayoutData(gd_scrolledCompositeWipe);

		compositeWipeContent = new Composite(scrolledCompositeWipe, SWT.NONE);
		compositeWipeContent.setLayout(new GridLayout(1, false));
		compositeWipeContent.setSize(compositeWipe.computeSize(SWT.DEFAULT, SWT.DEFAULT));

		scrolledCompositeWipe.setContent(compositeWipeContent);

		Label lblWipeMiscTA = new Label(compositeWipe, SWT.NONE);
		lblWipeMiscTA.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, false, false, 1, 1));
		lblWipeMiscTA.setText("Misc TA");

		ScrolledComposite scrolledCompositeWipeTA = new ScrolledComposite(compositeWipe, SWT.BORDER | SWT.H_SCROLL | SWT.V_SCROLL);
		GridData gd_scrolledCompositeWipeTA = new GridData(SWT.FILL, SWT.FILL, false, true, 1, 1);
		gd_scrolledCompositeWipeTA.heightHint = 80;
		scrolledCompositeWipeTA.setLayoutData(gd_scrolledCompositeWipeTA);

		compositeWipeTA = new Composite(scrolledCompositeWipeTA, SWT.NONE);
		compositeWipeTA.setLayout(new GridLayout(1, false));
		scrolledCompositeWipeTA.setContent(compositeWipeTA);
		compositeExclude.setLayout(new GridLayout(1, false));
		fd_compositeExclude = new FormData();
		fd_compositeExclude.top = new FormAttachment(compositeFilter, 6);
		fd_compositeExclude.left = new FormAttachment(0, 543);
		fd_compositeExclude.right = new FormAttachment(100, -10);
		fd_compositeExclude.bottom = new FormAttachment(compositeSettings, -6);
		compositeExclude.setLayoutData(fd_compositeExclude);

		Label lblExclude = new Label(compositeExclude, SWT.NONE);
		lblExclude.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 1, 1));
		lblExclude.setText("Exclude");

		Label lblNewLabel_1 = new Label(compositeExclude, SWT.NONE);
		lblNewLabel_1.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, false, false, 1, 1));
		lblNewLabel_1.setText("Sin");

		ScrolledComposite scrolledCompositeExclude = new ScrolledComposite(compositeExclude, SWT.BORDER | SWT.H_SCROLL | SWT.V_SCROLL);
		GridData gd_scrolledCompositeExclude = new GridData(SWT.FILL, SWT.FILL, true, false, 1, 1);
		gd_scrolledCompositeExclude.heightHint = 100;
		scrolledCompositeExclude.setLayoutData(gd_scrolledCompositeExclude);

		compositeExcludeContent = new Composite(scrolledCompositeExclude, SWT.NONE);
		GridLayout layoutExclude = new GridLayout();
        layoutExclude.numColumns = 1;
        compositeExcludeContent.setLayout(layoutExclude);
        compositeExcludeContent.setSize(compositeExcludeContent.computeSize(SWT.DEFAULT, SWT.DEFAULT));
		compositeExcludeContent.setSize(compositeExcludeContent.computeSize(SWT.DEFAULT, SWT.DEFAULT));
		scrolledCompositeExclude.setContent(compositeExcludeContent);

		Label lblNewLabel_2 = new Label(compositeExclude, SWT.NONE);
		lblNewLabel_2.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, false, false, 1, 1));
		lblNewLabel_2.setText("Misc TA");

		ScrolledComposite scrolledCompositeExcludeTA = new ScrolledComposite(compositeExclude, SWT.BORDER | SWT.H_SCROLL | SWT.V_SCROLL);
		GridData gd_scrolledCompositeExcludeTA = new GridData(SWT.FILL, SWT.FILL, false, true, 1, 1);
		gd_scrolledCompositeExcludeTA.heightHint = 80;
		scrolledCompositeExcludeTA.setLayoutData(gd_scrolledCompositeExcludeTA);

		compositeExcludeTA = new Composite(scrolledCompositeExcludeTA, SWT.NONE);
		compositeExcludeTA.setLayout(new GridLayout(1, false));
		scrolledCompositeExcludeTA.setContent(compositeExcludeTA);

	}

	public void feedContent(String pathname, String ftfname) {
		textSourceFolder.setText(pathname);
		comboUSBBuffer.setItems(new String[] {"4096K", "2048K", "1024K", "512K", "256K", "128K", "64K", "32K"});
		comboUSBBuffer.select(3);
		maxbuffer=comboUSBBuffer.getSelectionIndex();
	}

    private String formatSinInspection(
            FirmwareInspectionService.InspectionResult result) {

        StringBuilder report = new StringBuilder();

        report.append("SIN payload integrity: Passed\n");

        report.append("Components verified: ")
            .append(result.sinComponents().size())
            .append("\n");

        report.append("Data blocks verified: ")
            .append(result.totalBlocksVerified())
            .append("\n");

        report.append("Payload bytes verified: ")
            .append(result.totalBytesVerified())
            .append("\n");

        report.append("Unique certificates: ")
            .append(result.uniqueCertificates())
            .append("\n\n");

        var certificates = new java.util.LinkedHashMap<
            String,
            org.flashtool.flashsystem.SinCertificateInspector.CertificateInfo
        >();

        log.info("=== SIN component inspection ===");

        for (var component : result.sinComponents()) {

            var certificate = component.certificate();
            var integrity = component.integrity();

            certificates.putIfAbsent(
                certificate.sha256Fingerprint(),
                certificate
            );

            log.info(
                component.filename()
                + ": "
                + integrity.blocksVerified()
                + " blocks verified, "
                + integrity.bytesVerified()
                + " bytes verified, "
                + certificate.subject()
            );
        }

        for (var certificate : certificates.values()) {

            report.append(certificate.subject())
                .append("\n");

            report.append("Issuer: ")
                .append(certificate.issuer())
                .append("\n\n");

            log.info("Certificate subject: "
                + certificate.subject());

            log.info("Certificate issuer: "
                + certificate.issuer());

            log.info("Certificate serial: "
                + certificate.serialNumber());

            log.info("Certificate valid from: "
                + certificate.validFrom());

            log.info("Certificate valid until: "
                + certificate.validUntil());

            log.info("Certificate public key: "
                + certificate.publicKeyAlgorithm()
                + " " + certificate.publicKeyBits()
                + " bits");

            log.info("Certificate signature algorithm: "
                + certificate.certificateSignatureAlgorithm());

            log.info("Certificate SHA-256 fingerprint: "
                + certificate.sha256Fingerprint());

            log.info("Firmware signature length: "
                + certificate.firmwareSignatureLength()
                + " bytes");
        }

        report.append(
            "Full certificate details are available "
            + "in the Flashtool log.\n\n"
        );

        return report.toString();
    }

    private void inspectLegacyFirmware() {

        if (firms == null ||
                firms.getLegacyFirmwareFiles().isEmpty()) {
            return;
        }

        List<File> files = firms.getLegacyFirmwareFiles();

        MessageBox confirmation = new MessageBox(
            shlFirmwareSelector,
            SWT.ICON_INFORMATION | SWT.YES | SWT.NO
        );

        confirmation.setText("Unresolved firmware");

        confirmation.setMessage(
            String.join(
                "\n\n",
                firms.getLegacyFirmwareWarnings()
            )
            + "\n\nWould you like to inspect the embedded "
            + "Android firmware properties?\n\n"
            + "This is a read-only operation. "
            + "No firmware will be flashed."
        );

        if (confirmation.open() != SWT.YES) {
            return;
        }

        File selectedFile;

        if (files.size() == 1) {

            selectedFile = files.get(0);

        } else {

            FileDialog chooser = new FileDialog(
                shlFirmwareSelector, SWT.OPEN
            );

            chooser.setText("Select unresolved firmware");
            chooser.setFilterPath(textSourceFolder.getText());
            chooser.setFilterExtensions(
                new String[] {"*.ftf", "*.FTF"}
            );

            String selection = chooser.open();

            if (selection == null) {
                return;
            }

            selectedFile =
                new File(selection).getAbsoluteFile();

            if (!files.contains(selectedFile)) {

                WidgetTask.openOKBox(
                    shlFirmwareSelector,
                    "The selected file is not in the "
                    + "unresolved firmware list."
                );

                return;
            }
        }

        final File archive = selectedFile;

        AtomicReference<FirmwareInspectionService.InspectionResult>
            inspection = new AtomicReference<>();

        try {

            ProgressMonitorDialog progress =
                new ProgressMonitorDialog(shlFirmwareSelector);

            progress.run(true, false, monitor -> {

                monitor.beginTask(
                    "Inspecting firmware: " + archive.getName(),
                    IProgressMonitor.UNKNOWN
                );

                try {

                    inspection.set(
                        FirmwareInspectionService.inspect(
                            archive.toPath()
                        )
                    );

                } catch (Exception ex) {

                    throw new InvocationTargetException(ex);

                } finally {

                    monitor.done();
                }
            });

            FirmwareInspectionService.InspectionResult result =
                inspection.get();

            FirmwareBuildProperties properties =
                result.buildProperties();

            String resolvedVariant =
                result.resolveLegacyVariant(
                    model -> org.flashtool.system.Devices
                        .getDeviceFromVariant(model) != null
                );

            log.info(
                "Firmware archive SHA-256: "
                + result.archiveSha256()
            );

            log.info(
                "Resolved legacy variant: "
                + (resolvedVariant == null
                    ? "Unresolved"
                    : resolvedVariant)
            );

            if (resolvedVariant != null) {

                firms.addInspectedLegacyFirmware(
                    archive, result
                );

                int unresolvedCount =
                    firms.getLegacyFirmwareFiles().size();

                btnLegacyFirmware.setText(
                    "Unresolved firmware (" + unresolvedCount + ")"
                );

                btnLegacyFirmware.setEnabled(
                    unresolvedCount > 0
                );

                updateContent(false);
                treeViewerFirmwares.expandAll();
            }

            WidgetTask.openOKBox(
                shlFirmwareSelector,

                "Firmware inspection completed.\n\n"

                + "Archive: " + archive.getName() + "\n"
                + "Manifest identifier: "
                + result.manifestDevice() + "\n\n"

                + "Embedded model: "
                + properties.getModel() + "\n"

                + "Resolved variant: "
                + (resolvedVariant == null
                    ? "Unresolved"
                    : resolvedVariant)
                + "\n"

                + "Product: "
                + properties.getProductName() + "\n"

                + "Android version: "
                + properties.getAndroidVersion() + "\n"

                + "Build number: "
                + properties.getBuildNumber() + "\n"

                + "Fingerprint: "
                + properties.getFingerprint() + "\n\n"

                + formatSinInspection(result)

                + "Firmware authenticity: Unverified\n"
                + "Flashing authorisation: Not granted\n\n"

                + "The original firmware archive has not "
                + "been modified."
            );

        } catch (InvocationTargetException ex) {

            Throwable cause = ex.getCause();

            log.error("Firmware inspection failed", cause);

            WidgetTask.openOKBox(
                shlFirmwareSelector,
                "Firmware inspection failed:\n\n"
                + (cause == null
                    ? ex.getMessage()
                    : cause.getMessage())
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            log.warn("Firmware inspection interrupted");

        } catch (Exception ex) {

            log.error("Legacy firmware preview failed", ex);

            WidgetTask.openOKBox(
                shlFirmwareSelector,
                "Unable to prepare firmware preview:\n\n"
                + ex.getMessage()
            );
        }
    }

    private void validateLegacyPreview() {

        if (currentfirm == null
                || !currentfirm.isLegacyPreview()) {
            return;
        }

        final Firmware preview = currentfirm;

        AtomicReference<
            org.flashtool.flashsystem.LegacyFirmwarePreflight.Plan
        > validated = new AtomicReference<>();

        AtomicReference<LegacyFirmwareRecoveryWorkspace>
            prepared = new AtomicReference<>();

        try {

            ProgressMonitorDialog progress =
                new ProgressMonitorDialog(shlFirmwareSelector);

            progress.run(true, false, monitor -> {

                monitor.beginTask(
                    "Validating firmware: " + preview.getFilename(),
                    IProgressMonitor.UNKNOWN
                );

                try {

                    DeviceEntry device =
                        org.flashtool.system.Devices
                            .getDeviceFromVariant(preview.getDevice());

                    if (device == null) {
                        throw new java.io.IOException(
                            "Resolved device is not registered."
                        );
                    }

                    validated.set(
                        org.flashtool.flashsystem.LegacyFirmwarePreflight
                            .validate(
                                preview.getBundle(),
                                preview.getLegacyInspection(),
                                model -> org.flashtool.system.Devices
                                    .getDeviceFromVariant(model) != null,
                                java.nio.file.Path.of(device.getLoader()),
                                device.getLoaderMD5()
                            )
                    );

                    monitor.subTask(
                        "Preparing verified firmware components"
                    );

                    prepared.set(
                        LegacyFirmwareRecoveryWorkspace.prepare(
                            preview.getBundle(),
                            preview.getLegacyInspection(),
                            validated.get(),
                            model -> org.flashtool.system.Devices
                                .getDeviceFromVariant(model) != null,
                            java.nio.file.Path.of(device.getLoader()),
                            device.getLoaderMD5()
                        )
                    );

                    log.info(
                        "Verified firmware preparation passed."
                    );

                } catch (Exception ex) {

                    throw new InvocationTargetException(ex);

                } finally {

                    monitor.done();
                }
            });

            var plan = validated.get();

            log.info("=== Offline legacy firmware preflight ===");
            log.info("Device variant: " + plan.variant());
            log.info("Firmware version: " + plan.version());
            log.info("Archive SHA-256: " + plan.archiveSha256());
            log.info("Loader SHA-256: " + plan.loaderSha256());
            log.info("Selected components: "
                + plan.selectedComponents());

            log.info("Offline firmware preflight passed.");

            WidgetTask.openOKBox(
                shlFirmwareSelector,

                "Offline firmware validation passed.\n\n"
                + "Device: " + plan.variant() + "\n"
                + "Version: " + plan.version() + "\n\n"

                + "Selected components:\n"
                + String.join("\n", plan.selectedComponents())
                + "\n\n"

                + "Archive fingerprint: Verified\n"
                + "Prepared SIN fingerprints: Verified\n"
                + "Preparation workspace: Verified\n"
                + "Registered loader: Matched\n"
                + "TA files: Excluded\n"
                + "Final verification: Enabled\n\n"

                + "Firmware authenticity: Unverified\n"
                + "Flashing authorisation: Not granted\n\n"

                + "No phone was accessed or flashed."
            );

            if (simulate) {

                log.info(
                    "Simulation selected. Physical recovery refused."
                );

                return;
            }

            MessageDialog authorisation = new MessageDialog(
                shlFirmwareSelector,
                "Authorise legacy firmware recovery",
                null,

                "Device: " + plan.variant() + "\n"
                + "Firmware: " + plan.version() + "\n\n"

                + "This operation will erase existing user data "
                + "and reinstall the selected firmware.\n\n"

                + "Firmware integrity and compatibility have been "
                + "checked, but Sony's signatures have not been "
                + "independently authenticated.\n\n"

                + "A failed or incompatible flash may leave the "
                + "phone unusable.\n\n"

                + "Only continue if you accept these risks.",

                MessageDialog.WARNING,

                new String[] {
                    "Erase and flash",
                    "Identify only",
                    "Cancel"
                },

                2
            );

            int decision = authorisation.open();

            if (decision == 1) {

                identifyLegacyDevice(plan.variant());

            } else if (decision == 0) {

                final int recoveryBuffer = maxbuffer;

                progress.run(true, false, monitor -> {

                    monitor.beginTask(
                        "Authorising verified recovery workspace",
                        IProgressMonitor.UNKNOWN
                    );

                    try {

                        prepared.get().authoriseForFlash(
                            recoveryBuffer
                        );

                    } catch (Exception ex) {

                        throw new InvocationTargetException(ex);

                    } finally {

                        monitor.done();
                    }
                });

                log.warn(
                    "User explicitly authorised legacy firmware "
                    + "recovery, including data erasure."
                );

                shlFirmwareSelector.dispose();

                authorisedRecovery = prepared.getAndSet(null);
                flashConfirmed = true;
                result = null;
            }

        } catch (InvocationTargetException ex) {

            Throwable cause = ex.getCause();

            log.error("Offline firmware preflight failed", cause);

            WidgetTask.openOKBox(
                shlFirmwareSelector,
                "Offline firmware validation failed:\n\n"
                + (cause == null
                    ? ex.getMessage()
                    : cause.getMessage())
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            log.warn("Offline firmware validation interrupted");

        } finally {

            LegacyFirmwareRecoveryWorkspace unused =
                prepared.getAndSet(null);

            if (unused != null) {

                try {

                    unused.close();

                    log.info(
                        "Unused recovery workspace cleaned."
                    );

                } catch (Exception ex) {

                    log.error(
                        "Unable to clean recovery workspace", ex
                    );
                }
            }
        }
    }

    private void identifyLegacyDevice(String expectedModel) {

        AtomicReference<
            org.flashtool.flashsystem.S1DeviceIdentification.DeviceInfo
        > identified = new AtomicReference<>();

        try {

            String connection =
                WidgetTask.openWaitDeviceForFlashmode(
                    shlFirmwareSelector
                );

            if (!"OK".equals(connection)) {
                return;
            }

            ProgressMonitorDialog progress =
                new ProgressMonitorDialog(shlFirmwareSelector);

            progress.run(true, false, monitor -> {

                monitor.beginTask(
                    "Reading connected hardware model",
                    IProgressMonitor.UNKNOWN
                );

                try {

                    identified.set(
                        org.flashtool.flashsystem.S1DeviceIdentification
                            .identify(expectedModel)
                    );

                } catch (Exception ex) {

                    throw new InvocationTargetException(ex);

                } finally {

                    monitor.done();
                }
            });

            var device = identified.get();

            log.info(
                "Hardware identification passed: "
                + device.model()
            );

            log.info(
                "Boot version: " + device.bootVersion()
            );

            WidgetTask.openOKBox(
                shlFirmwareSelector,

                "Hardware identification passed.\n\n"
                + "Expected model: " + expectedModel + "\n"
                + "Connected model: " + device.model() + "\n"
                + "Boot version: " + device.bootVersion() + "\n\n"

                + "No loader was uploaded.\n"
                + "No partitions were flashed.\n\n"
                + "You may disconnect the phone."
            );

        } catch (InvocationTargetException ex) {

            Throwable cause = ex.getCause();

            log.error("Hardware identification failed", cause);

            WidgetTask.openOKBox(
                shlFirmwareSelector,

                "Hardware identification failed:\n\n"
                + (cause == null
                    ? ex.getMessage()
                    : cause.getMessage())
            );

        } catch (InterruptedException ex) {

            Thread.currentThread().interrupt();

            log.warn("Hardware identification interrupted");

        } finally {

            org.flashtool.system.DeviceChangedListener
                .enableDetection();
        }
    }

    public void updateContent(boolean folderchange) {

        if (folderchange) {

            currentfirm = null;
            result = null;

            firms = new TreeDevices(
                textSourceFolder.getText()
            );

            textFilter.setText("");
            treeViewerFirmwares.setInput(firms);

            int unresolvedCount =
                firms.getLegacyFirmwareWarnings().size();

            btnLegacyFirmware.setText(
                "Unresolved firmware (" + unresolvedCount + ")"
            );

            btnLegacyFirmware.setEnabled(
                unresolvedCount > 0
            );

            btnFlash.setText("Flash");
            btnFlash.setEnabled(false);
            btnCheckFinal.setEnabled(false);
            btnCheckFinal.setSelection(false);
        }

        treeViewerFirmwares.refresh();
        tableViewerContent.setInput(currentfirm);
        tableViewerContent.refresh();
        updateCheckBoxes();
    }

	public void updateCheckBoxes() {
		Control[] ctl = compositeWipeContent.getChildren();
		for (int i = 0;i<ctl.length;i++) {
			ctl[i].dispose();
		}
		ctl = compositeExcludeContent.getChildren();
		for (int i = 0;i<ctl.length;i++) {
			ctl[i].dispose();
		}
		ctl = compositeWipeTA.getChildren();
		for (int i = 0;i<ctl.length;i++) {
			ctl[i].dispose();
		}
		ctl = compositeExcludeTA.getChildren();
		for (int i = 0;i<ctl.length;i++) {
			ctl[i].dispose();
		}

		compositeWipeContent.setSize(compositeWipeContent.computeSize(SWT.DEFAULT, SWT.DEFAULT));
		compositeWipeContent.layout();
		compositeWipeTA.setSize(compositeWipeTA.computeSize(SWT.DEFAULT, SWT.DEFAULT));
		compositeWipeTA.layout();

		compositeExcludeContent.setSize(compositeExcludeContent.computeSize(SWT.DEFAULT, SWT.DEFAULT));
		compositeExcludeContent.layout();
		compositeExcludeTA.setSize(compositeExcludeTA.computeSize(SWT.DEFAULT, SWT.DEFAULT));
		compositeExcludeTA.layout();

		if (currentfirm!=null) {

		    Iterator<Category> wipe = result.getMeta().getWipe().iterator();
		    while (wipe.hasNext()) {
				Category categ = wipe.next();
				Button btnWipe = null;
				if (categ.isTa()) {
					btnWipe = new Button(compositeWipeTA, SWT.CHECK);
				}
				else {
					btnWipe = new Button(compositeWipeContent, SWT.CHECK);
				}
				btnWipe.setText(categ.getId());
				btnWipe.setSelection(categ.isEnabled());
				if (categ.getId().equals("SIMLOCK") && GlobalConfig.getProperty("devfeatures").equals("no"))
					btnWipe.setEnabled(false);
				if (categ.isTa()) {
					compositeWipeTA.setSize(compositeWipeTA.computeSize(SWT.DEFAULT, SWT.DEFAULT));
					compositeWipeTA.layout();
				}
				else {
					compositeWipeContent.setSize(compositeWipeContent.computeSize(SWT.DEFAULT, SWT.DEFAULT));
					compositeWipeContent.layout();
				}
				btnWipe.addSelectionListener(new SelectionAdapter() {
					@Override
					public void widgetSelected(SelectionEvent e) {
						Button b = (Button)e.widget;
					    if (b.getSelection()) {
					    	if (b.getText().equals("SIMLOCK")) WidgetTask.openOKBox(shlFirmwareSelector, "Including simlock can lead to loss of network");
					    	currentfirm.enableCateg(b.getText());
					    }
					    else currentfirm.disableCateg(b.getText());
					    tableViewerContent.setInput(currentfirm);
						tableViewerContent.refresh();
					}
				});
		    }

			Iterator<Category> exclude = result.getMeta().getExclude().iterator();
		    while (exclude.hasNext()) {
				Category categ = exclude.next();
				//if (!(categ.isSin() || categ.isBootDelivery())) continue;
				Button btnExclude = null;
				if (categ.isTa()) {
					btnExclude = new Button(compositeExcludeTA, SWT.CHECK);
				}
				else {
					btnExclude = new Button(compositeExcludeContent, SWT.CHECK);
				}
				btnExclude.setText(categ.getId());
				btnExclude.setSelection(!categ.isEnabled());
				compositeExcludeContent.setSize(compositeExcludeContent.computeSize(SWT.DEFAULT, SWT.DEFAULT));
				compositeExcludeContent.layout();
				if (categ.isTa()) {
					compositeExcludeTA.setSize(compositeExcludeTA.computeSize(SWT.DEFAULT, SWT.DEFAULT));
					compositeExcludeTA.layout();
				}
				else {
					compositeExcludeContent.setSize(compositeExcludeContent.computeSize(SWT.DEFAULT, SWT.DEFAULT));
					compositeExcludeContent.layout();
				}
				btnExclude.addSelectionListener(new SelectionAdapter() {
					@Override
					public void widgetSelected(SelectionEvent e) {
						Button b = (Button)e.widget;
					    if (b.getSelection()) currentfirm.disableCateg(b.getText());
					    else {
					    	if (b.getText().equals("SIMLOCK")) WidgetTask.openOKBox(shlFirmwareSelector, "Including simlock can lead to loss of network");
					    	currentfirm.enableCateg(b.getText());
					    }
					    tableViewerContent.setInput(currentfirm);
					    tableViewerContent.refresh();
					}
				});
		    }

		}
		tableViewerContent.setInput(currentfirm);
		tableViewerContent.refresh();
	}

	public void setProviders() {
		treeViewerFirmwares.setContentProvider(new MyTreeContentProvider());
		treeViewerFirmwares.setLabelProvider(new MyTreeLabelProvider());
		tableViewerContent.setContentProvider(new ContentContentProvider());
		tableViewerContent.setLabelProvider(new ContentLabelProvider());

	}
	public void setListeners() {

		shlFirmwareSelector.addListener(SWT.Close, new Listener() {
		      public void handleEvent(Event event) {
					result = null;
					shlFirmwareSelector.dispose();
		      }
		    });

		btnSourcefolder.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				DirectoryDialog dlg = new DirectoryDialog(shlFirmwareSelector);

		        // Set the initial filter path according
		        // to anything they've selected or typed in
		        dlg.setFilterPath(textSourceFolder.getText());

		        // Change the title bar text
		        dlg.setText("Directory chooser");

		        // Customizable message displayed in the dialog
		        dlg.setMessage("Select a directory");

		        // Calling open() will open and run the dialog.
		        // It will return the selected directory, or
		        // null if user cancels
		        String dir = dlg.open();
		        if (dir != null) {
		          // Set the text box to the new selection
		        	if (!textSourceFolder.getText().equals(dir)) {
		        		textSourceFolder.setText(dir);
		        		updateContent(true);
		        	}
		        }
			}
		});

		btnCancel.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				result = null;
				shlFirmwareSelector.dispose();
			}
		});

		btnFlash.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {

                if (currentfirm == null || result == null) {
                    return;
                }

                if (currentfirm.isLegacyPreview()) {
                    validateLegacyPreview();
                    return;
                }

                flashConfirmed = true;
                shlFirmwareSelector.dispose();
            }
        });

		treeFirmwares.addListener(SWT.Selection, new Listener() {
		      public void handleEvent(Event e) {

                btnFlash.setText("Flash");
		    	  if (treeFirmwares.getSelectionCount()==0) {
		    		  currentfirm=null;
		    		  result=null;
		    		  btnFlash.setEnabled(false);
		    		  btnCheckFinal.setSelection(false);
		    		  btnCheckFinal.setEnabled(false);
		    	  }
		    	  else {
			    	  TreeItem selection = treeFirmwares.getSelection()[0];
			    	  if (selection.getData() instanceof TreeDeviceCustomizationRelease) {
			    		  TreeDeviceCustomizationRelease rel = (TreeDeviceCustomizationRelease)selection.getData();
			    		  currentfirm=rel.getFirmware();
			    		  result=currentfirm.getBundle();
                btnFlash.setText(
                    currentfirm.isLegacyPreview()
                        ? "Validate"
                        : "Flash"
                );

                btnFlash.setEnabled(true);
                btnCheckFinal.setEnabled(
                    !currentfirm.isLegacyPreview()
                );
			    		  btnCheckFinal.setSelection(result.hasCmd25());
			    	  }
			    	  else {
			    		  btnFlash.setEnabled(false);
			    		  btnCheckFinal.setEnabled(false);
			    		  btnCheckFinal.setSelection(false);
			    		  currentfirm=null;
			    		  result=null;
			    	  }
		    	  }
	    		  if (tableViewerContent.getInput()!=currentfirm)
	    			  updateContent(false);

		      }
		    });

		textFilter.addMouseListener(new MouseAdapter() {
			@Override
			public void mouseDoubleClick(MouseEvent e) {
				String res = WidgetTask.openDeviceSelector(shlFirmwareSelector);
				if (res.length()>0) {
					DeviceEntry ent = new DeviceEntry(res);
					textFilter.setText(ent.getName());
					firms.setDeviceFilter(ent.getId());
					updateContent(false);
				}
			}
		});

		comboUSBBuffer.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				maxbuffer=comboUSBBuffer.getSelectionIndex();
			}
		});

		btnCheckSimulate.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				simulate = btnCheckSimulate.getSelection();
			}
		});

		btnFilter.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				if (textFilter.getText().length()>0) {
					textFilter.setText("");
					firms.setDeviceFilter("");
					updateContent(false);
				}
			}
		});

		btnCheckFinal.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				if (btnCheckFinal.getSelection()) {
					WidgetTask.openOKBox(shlFirmwareSelector, "Warning, this option will not be used if a FSC script is found");
				}
				if (result!=null)
					result.setCmd25(btnCheckFinal.getSelection()?"true":"false");
			}
		});

	}
}
