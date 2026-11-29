import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Image Steganography Tool
 * Hides UTF-8 text in the least significant bits of PNG pixel red channels.
 * Save encoded images as PNG to avoid lossy compression.
 */
public class ImageSteganographyTool extends JFrame {
    private static final byte[] MAGIC = new byte[]{'S', 'T', 'G', '1'};

    private File selectedEncodeImage;
    private File selectedDecodeImage;
    private final JLabel encodeImageLabel = new JLabel("No image selected");
    private final JLabel decodeImageLabel = new JLabel("No image selected");
    private final JTextArea messageToHide = new JTextArea(7, 35);
    private final JTextArea extractedMessage = new JTextArea(7, 35);

    public ImageSteganographyTool() {
        super("Image Steganography Tool");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(720, 570);
        setLocationRelativeTo(null);
        setMinimumSize(new Dimension(620, 500));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Hide Message", createEncodePanel());
        tabs.addTab("Extract Message", createDecodePanel());
        add(tabs);
    }

    private JPanel basePanel() {
        JPanel panel = new JPanel();
        panel.setBorder(new EmptyBorder(18, 18, 18, 18));
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    private JPanel createEncodePanel() {
        JPanel panel = basePanel();
        panel.add(new JLabel("1. Choose a PNG or other image"));
        JButton choose = new JButton("Choose Image");
        choose.addActionListener(e -> {
            File file = chooseImage();
            if (file != null) {
                selectedEncodeImage = file;
                encodeImageLabel.setText(file.getAbsolutePath());
            }
        });
        panel.add(choose);
        panel.add(encodeImageLabel);
        panel.add(Box.createVerticalStrut(14));

        panel.add(new JLabel("2. Enter the secret text"));
        messageToHide.setLineWrap(true);
        messageToHide.setWrapStyleWord(true);
        panel.add(new JScrollPane(messageToHide));
        panel.add(Box.createVerticalStrut(14));

        JButton hide = new JButton("Hide Message and Save PNG");
        hide.addActionListener(e -> hideMessage());
        panel.add(hide);
        panel.add(Box.createVerticalGlue());
        panel.add(new JLabel("Tip: The output is saved as PNG. Avoid JPEG because it can destroy hidden data."));
        return panel;
    }

    private JPanel createDecodePanel() {
        JPanel panel = basePanel();
        panel.add(new JLabel("1. Choose the PNG image containing a hidden message"));
        JButton choose = new JButton("Choose Image");
        choose.addActionListener(e -> {
            File file = chooseImage();
            if (file != null) {
                selectedDecodeImage = file;
                decodeImageLabel.setText(file.getAbsolutePath());
            }
        });
        panel.add(choose);
        panel.add(decodeImageLabel);
        panel.add(Box.createVerticalStrut(14));

        JButton extract = new JButton("Extract Message");
        extract.addActionListener(e -> extractMessage());
        panel.add(extract);
        panel.add(Box.createVerticalStrut(14));

        panel.add(new JLabel("2. Extracted text"));
        extractedMessage.setEditable(false);
        extractedMessage.setLineWrap(true);
        extractedMessage.setWrapStyleWord(true);
        panel.add(new JScrollPane(extractedMessage));
        return panel;
    }

    private File chooseImage() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                "Image files (PNG, JPG, BMP)", "png", "jpg", "jpeg", "bmp"));
        return chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION
                ? chooser.getSelectedFile() : null;
    }

    private void hideMessage() {
        if (selectedEncodeImage == null) {
            showError("Please choose an image first.");
            return;
        }
        String text = messageToHide.getText();
        if (text == null || text.isEmpty()) {
            showError("Please enter a message to hide.");
            return;
        }

        try {
            BufferedImage source = ImageIO.read(selectedEncodeImage);
            if (source == null) throw new IllegalArgumentException("The selected file is not a supported image.");

            byte[] messageBytes = text.getBytes(StandardCharsets.UTF_8);
            ByteBuffer payloadBuffer = ByteBuffer.allocate(MAGIC.length + Integer.BYTES + messageBytes.length);
            payloadBuffer.put(MAGIC);
            payloadBuffer.putInt(messageBytes.length);
            payloadBuffer.put(messageBytes);
            byte[] payload = payloadBuffer.array();

            long requiredBits = (long) payload.length * 8;
            long availableBits = (long) source.getWidth() * source.getHeight();
            if (requiredBits > availableBits) {
                throw new IllegalArgumentException("Message is too large for this image.\n"
                        + "Required: " + requiredBits + " bits; available: " + availableBits + " bits.");
            }

            BufferedImage encoded = new BufferedImage(source.getWidth(), source.getHeight(),
                    BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = encoded.createGraphics();
            g.drawImage(source, 0, 0, null);
            g.dispose();

            int bitIndex = 0;
            for (int y = 0; y < encoded.getHeight() && bitIndex < requiredBits; y++) {
                for (int x = 0; x < encoded.getWidth() && bitIndex < requiredBits; x++) {
                    int argb = encoded.getRGB(x, y);
                    int bit = (payload[bitIndex / 8] >> (7 - (bitIndex % 8))) & 1;
                    int red = (argb >> 16) & 0xFF;
                    red = (red & 0xFE) | bit;
                    int updated = (argb & 0xFF00FFFF) | (red << 16);
                    encoded.setRGB(x, y, updated);
                    bitIndex++;
                }
            }

            JFileChooser chooser = new JFileChooser();
            chooser.setSelectedFile(new File("encoded_image.png"));
            if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
                File output = chooser.getSelectedFile();
                String path = output.getAbsolutePath();
                if (!path.toLowerCase().endsWith(".png")) output = new File(path + ".png");
                if (!ImageIO.write(encoded, "png", output)) {
                    throw new IllegalStateException("Could not write PNG output.");
                }
                JOptionPane.showMessageDialog(this, "Message hidden successfully!\nSaved to:\n"
                        + output.getAbsolutePath(), "Success", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Exception ex) {
            showError(ex.getMessage() == null ? "An unexpected error occurred." : ex.getMessage());
        }
    }

    private void extractMessage() {
        if (selectedDecodeImage == null) {
            showError("Please choose an image first.");
            return;
        }
        try {
            BufferedImage image = ImageIO.read(selectedDecodeImage);
            if (image == null) throw new IllegalArgumentException("The selected file is not a supported image.");

            long pixelCount = (long) image.getWidth() * image.getHeight();
            if (pixelCount < (MAGIC.length + Integer.BYTES) * 8L) {
                throw new IllegalArgumentException("This image is too small to contain a message.");
            }

            byte[] header = readBytesFromPixels(image, MAGIC.length + Integer.BYTES);
            ByteBuffer headerBuffer = ByteBuffer.wrap(header);
            for (byte expected : MAGIC) {
                if (headerBuffer.get() != expected) {
                    throw new IllegalArgumentException("No message created by this tool was found in the image.");
                }
            }
            int messageLength = headerBuffer.getInt();
            if (messageLength < 0 || (long) (MAGIC.length + Integer.BYTES + messageLength) * 8L > pixelCount) {
                throw new IllegalArgumentException("The image contains an invalid or incomplete message.");
            }

            byte[] allBytes = readBytesFromPixels(image, MAGIC.length + Integer.BYTES + messageLength);
            byte[] message = new byte[messageLength];
            System.arraycopy(allBytes, MAGIC.length + Integer.BYTES, message, 0, messageLength);
            extractedMessage.setText(new String(message, StandardCharsets.UTF_8));
        } catch (Exception ex) {
            showError(ex.getMessage() == null ? "An unexpected error occurred." : ex.getMessage());
        }
    }

    private byte[] readBytesFromPixels(BufferedImage image, int byteCount) {
        byte[] result = new byte[byteCount];
        int totalBits = byteCount * 8;
        int bitIndex = 0;
        for (int y = 0; y < image.getHeight() && bitIndex < totalBits; y++) {
            for (int x = 0; x < image.getWidth() && bitIndex < totalBits; x++) {
                int red = (image.getRGB(x, y) >> 16) & 0xFF;
                int bit = red & 1;
                result[bitIndex / 8] = (byte) ((result[bitIndex / 8] << 1) | bit);
                bitIndex++;
            }
        }
        return result;
    }

    private void showError(String message) {
        JOptionPane.showMessageDialog(this, message, "Error", JOptionPane.ERROR_MESSAGE);
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new ImageSteganographyTool().setVisible(true));
    }
}
