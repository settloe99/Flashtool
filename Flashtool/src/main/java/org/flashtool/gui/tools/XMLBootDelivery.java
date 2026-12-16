package org.flashtool.gui.tools;

import org.flashtool.gui.TARestore;

import lombok.extern.slf4j.Slf4j;

import org.jdom2.Document;
import org.jdom2.JDOMException;
import org.jdom2.Element;
import java.io.File;
import java.io.IOException;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.Properties;
import java.util.Vector;

@Slf4j
public class XMLBootDelivery {

	private Vector<XMLBootConfig> bootconfigs = new Vector<XMLBootConfig>();
	private String bootversion;

    public XMLBootDelivery(File xmlsource)
            throws IOException, JDOMException {

        Document document =
            SecureFirmwareXml.read(xmlsource);

        Element root = document.getRootElement();

        String spaceid =
            SecureFirmwareXml.requireAttribute(
                root, "SPACE_ID"
            );

        String version =
            SecureFirmwareXml.requireAttribute(
                root, "VERSION"
            );

        bootversion = version.replace(
            spaceid, ""
        ).trim();

        if (bootversion.startsWith("_")) {

            bootversion = bootversion.substring(1);
        }

        for (Element element : root.getChildren()) {

            String name =
                SecureFirmwareXml.requireAttribute(
                    element, "NAME"
                );

            XMLBootConfig config =
                new XMLBootConfig(name);

            Element bootConfig =
                SecureFirmwareXml.requireChild(
                    element, "BOOT_CONFIG"
                );

            Element taFile =
                bootConfig.getChild("FILE");

            if (taFile != null) {

                config.setTA(
                    SecureFirmwareXml.validateDeliveryPath(
                        taFile.getAttributeValue("PATH")
                    )
                );
            }

            Element bootImages =
                SecureFirmwareXml.requireChild(
                    element, "BOOT_IMAGES"
                );

            for (Element image : bootImages.getChildren()) {

                config.addFile(
                    SecureFirmwareXml.validateDeliveryPath(
                        image.getAttributeValue("PATH")
                    )
                );
            }

            Element attributes =
                SecureFirmwareXml.requireChild(
                    element, "ATTRIBUTES"
                );

            String value =
                attributes.getAttributeValue("VALUE");

            if (value == null) {

                throw new IOException(
                    "Missing boot configuration attributes."
                );
            }

            try {

                config.setAttributes(value);

            } catch (IllegalArgumentException ex) {

                throw new IOException(
                    "Invalid boot configuration attributes: "
                    + name,
                    ex
                );
            }

            bootconfigs.add(config);
        }
    }

	public boolean mustUpdate(String bootver) {
		log.info("Phone boot version : "+bootver+". Boot delivery version : "+getBootVersion());
		bootver = bootver.toUpperCase();
		String deliveryver = getBootVersion().toUpperCase();
		if (bootver.equals(deliveryver)) return false;
		return true;
	}

	public String getBootVersion() {
		return bootversion;
	}

	public Enumeration<XMLBootConfig> getBootConfigs() {
		return bootconfigs.elements();
	}

	public Enumeration<Object> getFiles() {
		Properties flist = new Properties();
		Enumeration<XMLBootConfig> e = bootconfigs.elements();
		while (e.hasMoreElements()) {
			XMLBootConfig bc = e.nextElement();
			if (bc.getTA().length()>0)
				flist.setProperty(bc.getTA(), bc.getTA());
			Iterator<String>fl = bc.getFiles().iterator();
			while (fl.hasNext()) {
				String f = fl.next();
				flist.setProperty(f, f);
			}
		}
        return flist.keys();
	}

}