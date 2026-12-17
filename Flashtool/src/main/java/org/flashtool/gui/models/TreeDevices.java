package org.flashtool.gui.models;

import java.io.File;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.jar.JarFile;

import org.flashtool.flashsystem.FirmwareIdentity;
import org.flashtool.gui.TARestore;
import org.flashtool.gui.tools.FtfFilter;
import org.flashtool.system.DeviceEntry;
import org.flashtool.system.Devices;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class TreeDevices {

	  private List<TreeDevice> devices;

      private final List<String> legacyFirmwareWarnings =
          new LinkedList<String>();

      private final List<File> legacyFirmwareFiles =
          new LinkedList<File>();
	  String devicefilter = "";

	  public TreeDevices(String srcFolder) {
		  devices = new LinkedList<TreeDevice>();
		  File dir = new File(srcFolder);
		  File[] chld = dir.listFiles(new FtfFilter(""));
		  for(int i = 0; i < chld.length; i++) {
				try {
					JarFile jf = new JarFile(chld[i]);

                    FirmwareIdentity identity = FirmwareIdentity.read(jf);

                    String model = identity.getManifestDevice();

                    String registeredVariant = identity.getRegisteredVariant(
                        variant -> Devices.getDeviceFromVariant(variant) != null
                    );

                    DeviceEntry ent = registeredVariant == null
                        ? null
                        : Devices.getDeviceFromVariant(registeredVariant);

                    if (ent == null) {

                        if (!identity.getLegacyCandidates().isEmpty()) {

                            String warning =
                                "Legacy firmware bundle " + chld[i].getName()
                                + ": historical device identifier '" + model + "'"
                                + "; candidate variants: "
                                + identity.getLegacyCandidates()
                                + "; exact firmware variant requires verification";

                            legacyFirmwareWarnings.add(warning);
                            legacyFirmwareFiles.add(chld[i].getAbsoluteFile());

                            log.warn(warning);

                        } else {

                            log.warn(
                                "Ignoring firmware bundle " + chld[i].getName()
                                + ": unrecognised device identifier '" + model + "'"
                            );
                        }
                    }

                    if (ent!=null) {
						if (contains(ent.getId())) {
							TreeDevice dev = get(ent.getId());
							dev.addVariant(chld[i],jf);
						}
						else {
							TreeDevice dev=new TreeDevice(ent.getId(),ent.getName(),chld[i],jf);
							devices.add(dev);
						}
					}
					jf.close();
				}
				catch (Exception e) {
					e.printStackTrace();
				}
			}
	  }

      public Firmware addInspectedLegacyFirmware(
            File file,
            org.flashtool.flashsystem.FirmwareInspectionService
                .InspectionResult inspection) throws Exception {

        File archive = file.getAbsoluteFile();

        int index = legacyFirmwareFiles.indexOf(archive);

        if (index < 0) {
            throw new java.io.IOException(
                "Archive is not in the unresolved firmware list."
            );
        }

        String variant = inspection.resolveLegacyVariant(
            model -> Devices.getDeviceFromVariant(model) != null
        );

        if (variant == null) {
            throw new java.io.IOException(
                "Legacy firmware variant remains unresolved."
            );
        }

        if (!inspection.matchesArchive(archive.toPath())) {
            throw new java.io.IOException(
                "Firmware archive changed after inspection."
            );
        }

        DeviceEntry device =
            Devices.getDeviceFromVariant(variant);

        try (JarFile jar = new JarFile(archive)) {

            FirmwareIdentity identity =
                FirmwareIdentity.read(jar);

            if (!java.util.Objects.equals(
                    identity.getManifestDevice(),
                    inspection.manifestDevice())) {

                throw new java.io.IOException(
                    "Firmware manifest changed after inspection."
                );
            }

            var attributes =
                jar.getManifest().getMainAttributes();

            String version = attributes.getValue("version");
            String branding = attributes.getValue("branding");

            if (version == null || version.isBlank()
                    || branding == null || branding.isBlank()) {

                throw new java.io.IOException(
                    "Firmware manifest metadata is incomplete."
                );
            }

            Firmware firmware = new Firmware(
                archive.getAbsolutePath(),
                variant,
                version,
                branding,
                inspection
            );

            try {

                if (!inspection.matchesArchive(archive.toPath())
                        || !java.util.Objects.equals(
                            firmware.getBundle().getDevice(),
                            inspection.manifestDevice())) {

                    throw new java.io.IOException(
                        "Firmware archive changed during preparation."
                    );
                }

                TreeDevice existing = get(device.getId());

                if (existing == null) {

                    devices.add(
                        new TreeDevice(
                            device.getId(),
                            device.getName(),
                            firmware
                        )
                    );

                } else {

                    existing.addVariant(firmware);
                }

            } catch (Exception ex) {

                firmware.getBundle().close();
                throw ex;
            }

            legacyFirmwareFiles.remove(index);
            legacyFirmwareWarnings.remove(index);

            return firmware;
        }
      }

      public List<String> getLegacyFirmwareWarnings() {
            return Collections.unmodifiableList(
                legacyFirmwareWarnings
            );
        }

      public List<File> getLegacyFirmwareFiles() {
            return Collections.unmodifiableList(
                legacyFirmwareFiles
            );
        }

	  public void setDeviceFilter(String id) {
		  devicefilter = id;
	  }

	  public List<TreeDevice> getContent() {
		  LinkedList<TreeDevice> filtereddevices = new LinkedList<TreeDevice>();
		  if (devicefilter.length()>0) {
			  DeviceEntry entry = Devices.getDevice(devicefilter);
			  Iterator<TreeDevice> i = devices.listIterator();
			  while (i.hasNext()) {
				  TreeDevice f = i.next();
				  if (f.getDevice().equals(devicefilter))
					  filtereddevices.add(f);
			  }
			  return filtereddevices;
		  }
		  else
			  return devices;
	  }

	  public boolean hasDevices() {
		  return !getContent().isEmpty();
	  }

	  public boolean contains(String devid) {
		  Iterator<TreeDevice> idev = devices.iterator();
		  while (idev.hasNext()) {
			  TreeDevice dev = idev.next();
			  if (dev.getDevice().equals(devid)) return true;
		  }
		  return false;
	  }

	  public TreeDevice get(String devid) {
		  Iterator<TreeDevice> idev = devices.iterator();
		  while (idev.hasNext()) {
			  TreeDevice dev = idev.next();
			  if (dev.getDevice().equals(devid)) return dev;
		  }
		  return null;
	  }

}