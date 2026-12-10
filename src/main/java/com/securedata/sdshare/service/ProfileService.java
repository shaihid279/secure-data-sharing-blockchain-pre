package com.securedata.sdshare.service;

import com.securedata.sdshare.crypto.CryptoException;
import com.securedata.sdshare.crypto.KeyVault;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Iterator;
import java.util.Optional;

/** Profile details, profile photo and password change. */
@Service
public class ProfileService {

    private static final int AVATAR_SIZE = 256;
    private static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;
    private static final long MAX_PIXELS = 20_000_000L;

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final BlockchainService chain;
    private final Path avatarDir;

    public ProfileService(UserRepository users, PasswordEncoder encoder, BlockchainService chain,
                          @Value("${app.storage.dir}") String storageDir) {
        this.users = users;
        this.encoder = encoder;
        this.chain = chain;
        this.avatarDir = Paths.get(storageDir).toAbsolutePath().normalize().resolve("avatars");
    }

    /**
     * Updates everything an account holder may change except the e-mail address (it is the login and is written
     * to the ledger). Members of a company keep the company name and change their department instead of the
     * organization; everybody else changes the organization.
     */
    public void updateDetails(User user, String fullName, String organization, String department) {
        String name = fullName == null ? "" : fullName.trim();
        if (name.isEmpty() || name.length() > 100) {
            throw new IllegalArgumentException("Full name is required and must be at most 100 characters.");
        }
        if (user.isCompanyMember()) {
            String dept = department == null ? "" : department.trim();
            if (dept.isEmpty() || dept.length() > 100) {
                throw new IllegalArgumentException("Department is required and must be at most 100 characters.");
            }
            user.setDepartment(dept);
        } else {
            String org = organization == null ? "" : organization.trim();
            if (org.length() > 120) {
                throw new IllegalArgumentException("Organization must be at most 120 characters.");
            }
            user.setOrganization(org.isEmpty() ? null : org);
        }
        user.setFullName(name);
        users.save(user);
    }

    /** Re-protects the user's private key with the new password; the key pair itself does not change. */
    public void changePassword(User user, String current, String next) {
        if (current == null || !encoder.matches(current, user.getPasswordHash())) {
            throw new IllegalArgumentException("Your current password is incorrect.");
        }
        if (!PasswordPolicy.isStrong(next)) {
            throw new IllegalArgumentException(PasswordPolicy.MESSAGE);
        }
        if (current.equals(next)) {
            throw new IllegalArgumentException("The new password must be different from the current one.");
        }
        BigInteger secret;
        try {
            secret = KeyVault.unwrap(user.getWrappedSecret(), current.toCharArray());
        } catch (CryptoException e) {
            throw new IllegalArgumentException("Your current password is incorrect.");
        }
        user.setWrappedSecret(KeyVault.wrap(secret, next.toCharArray()));
        user.setPasswordHash(encoder.encode(next));
        users.save(user);
        chain.record(TxType.PASSWORD_CHANGED, null, user.getId(), user.getEmail(), null,
                "Password changed and private key re-protected");
    }

    /**
     * Accepts JPEG, PNG, GIF or BMP, verifies it is really an image, crops it to a square, scales it to
     * 256x256 and stores it as PNG. Re-encoding removes any hidden payload from the original file.
     */
    public void savePhoto(Long userId, byte[] data) {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("Please choose an image.");
        }
        if (data.length > MAX_PHOTO_BYTES) {
            throw new IllegalArgumentException("The photo must be smaller than 5 MB.");
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("The file is not a supported image (use JPG, PNG, GIF or BMP).");
            }
            ImageReader reader = readers.next();
            BufferedImage source;
            try {
                reader.setInput(input);
                if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
                    throw new IllegalArgumentException("The image dimensions are too large.");
                }
                source = reader.read(0);
            } finally {
                reader.dispose();
            }
            int side = Math.min(source.getWidth(), source.getHeight());
            BufferedImage square = source.getSubimage((source.getWidth() - side) / 2, (source.getHeight() - side) / 2, side, side);
            BufferedImage avatar = new BufferedImage(AVATAR_SIZE, AVATAR_SIZE, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = avatar.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(square, 0, 0, AVATAR_SIZE, AVATAR_SIZE, null);
            g.dispose();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(avatar, "png", out);
            Files.createDirectories(avatarDir);
            Files.write(photoPath(userId), out.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("The photo could not be processed.", e);
        }
    }

    public Optional<byte[]> photoOf(Long userId) {
        try {
            Path path = photoPath(userId);
            return Files.exists(path) ? Optional.of(Files.readAllBytes(path)) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    public boolean hasPhoto(Long userId) {
        return Files.exists(photoPath(userId));
    }

    public void deletePhoto(Long userId) {
        try {
            Files.deleteIfExists(photoPath(userId));
        } catch (IOException e) {
            throw new IllegalStateException("The photo could not be removed.", e);
        }
    }

    private Path photoPath(Long userId) {
        return avatarDir.resolve(userId + ".png");
    }
}