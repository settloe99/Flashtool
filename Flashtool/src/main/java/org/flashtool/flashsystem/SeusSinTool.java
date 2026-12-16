package org.flashtool.flashsystem;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.util.zip.GZIPInputStream;
import javax.crypto.NoSuchPaddingException;
import org.flashtool.system.AESInputStream;
import org.flashtool.system.OS;
import org.flashtool.system.RC4InputStream;
import org.flashtool.system.RC4OutputStream;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class SeusSinTool {


    public static void decryptAndExtract(String fileset)
            throws Exception {

        Path source = Path.of(fileset)
            .toAbsolutePath().normalize();

        decryptAndExtract(
            List.of(source),
            source.getParent().resolve("decrypted")
        );
    }

    public static Path decryptAndExtract(
            List<Path> sources,
            Path destination) throws Exception {

        if (sources == null || sources.isEmpty()) {

            throw new IOException(
                "No firmware filesets selected."
            );
        }

        try (var workspace =
                new SeusExtractionWorkspace(destination)) {

            for (Path source : sources) {

                log.info(
                    "Decoding " + source.getFileName()
                );

                Path decoded = workspace.decode(source);

                byte[] header = readHeader(decoded);

                if (isZip(header)) {

                    stageArchive(
                        workspace, decoded, "", false, 0
                    );

                } else {

                    String name;

                    if (header.length > 0
                            && header[0] == 1) {

                        name = SeusRawSinInspector
                            .recognise(decoded);

                    } else {

                        name = SeusRawTaInspector
                            .recognise(decoded);
                    }

                    workspace.addDownloadFile(
                        decoded, name
                    );
                }
            }

            return workspace.publish();
        }
    }

    public static Path prepareDownloadedDirectory(
            Path source) throws IOException {

        Path directory = source.toRealPath();

        try (var workspace =
                new SeusExtractionWorkspace(
                    directory.resolve("decrypted")
                )) {

            try (var entries =
                    Files.newDirectoryStream(directory)) {

                for (Path entry : entries) {

                    String name = entry.getFileName()
                        .toString();

                    String lower = name.toLowerCase(
                        Locale.ROOT
                    );

                    if (lower.equals("boot")
                            || lower.equals("partition")) {

                        if (!Files.isDirectory(
                                entry,
                                LinkOption.NOFOLLOW_LINKS)) {

                            throw new IOException(
                                "Invalid firmware directory: "
                                    + name
                            );
                        }

                        stagePlainDirectory(
                            workspace, directory, entry
                        );

                    } else if (
                            lower.endsWith(".sin")
                            || lower.endsWith(".sinb")
                            || lower.endsWith(".ta")
                            || lower.endsWith(".tab")
                            || lower.endsWith(".fsc")
                            || lower.endsWith(".zip")
                            || lower.endsWith(".xml")) {

                        if (lower.equals("fwinfo.xml")) {
                            continue;
                        }

                        Path staged =
                            workspace.copyPlain(entry);

                        stageEntry(
                            workspace, staged, name, 0
                        );
                    }
                }
            }

            return workspace.publish();
        }
    }

    private static void stagePlainDirectory(
            SeusExtractionWorkspace workspace,
            Path root,
            Path directory) throws IOException {

        try (var paths = Files.walk(directory, 32)) {

            var iterator = paths.iterator();

            while (iterator.hasNext()) {

                Path entry = iterator.next();

                if (Files.isDirectory(
                        entry, LinkOption.NOFOLLOW_LINKS)) {

                    continue;
                }

                String name = root.relativize(entry)
                    .toString()
                    .replace(File.separatorChar, '/');

                Path staged = workspace.copyPlain(entry);

                stageEntry(
                    workspace, staged, name, 0
                );
            }
        }
    }

    private static void stageArchive(
            SeusExtractionWorkspace workspace,
            Path archive,
            String prefix,
            boolean partition,
            int depth) throws IOException {

        Path extracted = partition
            ? workspace.unpackPartitionZip(archive)
            : workspace.unpackZip(archive);

        boolean found = false;

        try (var paths = Files.walk(extracted)) {

            var iterator = paths.iterator();

            while (iterator.hasNext()) {

                Path entry = iterator.next();

                if (Files.isDirectory(
                        entry, LinkOption.NOFOLLOW_LINKS)) {

                    continue;
                }

                String name = prefix
                    + extracted.relativize(entry)
                        .toString()
                        .replace(File.separatorChar, '/');

                stageEntry(
                    workspace, entry, name, depth
                );

                found = true;
            }
        }

        if (!found) {

            throw new IOException(
                "Firmware archive contains no files."
            );
        }
    }

    private static void stageEntry(
            SeusExtractionWorkspace workspace,
            Path entry,
            String name,
            int depth) throws IOException {

        String lower = name.toLowerCase(Locale.ROOT);

        boolean zip = isZip(readHeader(entry));

        if (zip || lower.endsWith(".zip")) {

            if (!zip) {

                throw new IOException(
                    "Invalid nested ZIP archive: " + name
                );
            }

            if (depth >= 1) {

                throw new IOException(
                    "Nested firmware archive depth exceeded."
                );
            }

            int extension = name.lastIndexOf('.');
            int separator = name.lastIndexOf('/');

            if (extension <= separator + 1) {

                throw new IOException(
                    "Invalid nested archive name: " + name
                );
            }

            String folder = name.substring(
                0, extension
            );

            boolean partition =
                lower.equals("partition.zip");

            stageArchive(
                workspace,
                entry,
                folder + "/",
                partition,
                depth + 1
            );

        } else {

            workspace.addDownloadFile(entry, name);
        }
    }

    private static byte[] readHeader(Path source)
            throws IOException {

        try (var input = Files.newInputStream(
                source, LinkOption.NOFOLLOW_LINKS)) {

            return input.readNBytes(4);
        }
    }

    private static boolean isZip(byte[] header) {

        return header.length == 4
            && header[0] == 0x50
            && header[1] == 0x4B
            && (
                (header[2] == 3 && header[3] == 4)
                || (header[2] == 5 && header[3] == 6)
                || (header[2] == 7 && header[3] == 8)
            );
    }

	public static boolean decrypt(File enc, File dec)  {
		if (decryptGzipped(enc,dec)) return true;
		if (decryptAES(enc,dec)) return true;
		if (decryptRC4(enc,dec)) return true;
		return decryptAsIs(enc,dec);
	}

	public static boolean decryptAsIs(File enc, File dec) {
		FileInputStream localFileInputStream=null;
		try {
			localFileInputStream = new FileInputStream(enc);
			OS.writeToFile(localFileInputStream, dec);
		    localFileInputStream.close();
		    return true;
		} catch (Exception e) {
			try {
			    localFileInputStream.close();
			    dec.delete();
			} catch (Exception e1) {}
		    return false;
		}		
	}
	
	public static boolean decryptGzipped(File enc, File dec) {
		GZIPInputStream localGZIPInputStream=null;
		try {
			localGZIPInputStream = new GZIPInputStream(new FileInputStream(enc));
			OS.writeToFile(localGZIPInputStream, dec);
		    localGZIPInputStream.close();
		    return true;
		} catch (Exception e) {
			try {
			    localGZIPInputStream.close();
			    dec.delete();
			} catch (Exception e1) {}
		    return false;
		}
	}

	public static boolean decryptAES(File enc, File dec) {
		GZIPInputStream localEncodedStream = null;
		try {
		    localEncodedStream = new GZIPInputStream(new AESInputStream(new FileInputStream(enc)));
		    OS.writeToFile(localEncodedStream, dec);
		    localEncodedStream.close();				
		    return true;
		} catch (Exception e) {
			try {
				localEncodedStream.close();
				dec.delete();
			} catch (Exception e1) {}
		    return false;
		}
	}

	public static boolean decryptRC4(File enc, File dec) {
		GZIPInputStream localEncodedStream = null;
		try {
		    localEncodedStream = new GZIPInputStream(new RC4InputStream(new FileInputStream(enc)));
		    OS.writeToFile(localEncodedStream, dec);
		    localEncodedStream.close();				
		    return true;
		} catch (Exception e) {
			try {
				localEncodedStream.close();
				dec.delete();
			} catch (Exception e1) {}
		    return false;
		}
	}

	public static void encryptRC4(String tgzfile) throws InvalidKeyException, NoSuchAlgorithmException, NoSuchPaddingException {
		  byte[] buf = new byte[1024];
	      try {
	    	  String outname = tgzfile.replaceAll(".tgz", ".sin");
	    	  FileInputStream in = new FileInputStream(tgzfile);
	    	  RC4OutputStream out = new RC4OutputStream(new FileOutputStream(outname));
	    	  int len;
	    	  while((len = in.read(buf)) >= 0) {
	    		  if (len > 0)
	    			  out.write(buf, 0, len);
	    	  }
	    	  out.flush();
	    	  out.close();
	    	  in.close();
	      } catch(IOException e) {
	        e.printStackTrace();
	      }
	}

	public static File getFile(File file) {
		if (file.exists()) {
			int i=1;
			String folder = file.getParent();
			int point = file.getName().lastIndexOf(".");
			if (point==-1) return file;
			String name = file.getName().substring(0,point);
			String ext = file.getName().substring(point+1);
			while (new File(folder+File.separator+name+i+"."+ext).exists()) {
				i++;
			}
			return new File(folder+File.separator+name+i+"."+ext);
		}
		else return file;
	}

}