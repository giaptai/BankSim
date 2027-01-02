package common.crypto;

import java.security.InvalidKeyException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;

import javax.crypto.KeyAgreement;

import common.constants.AppConstants;

/**
 * 
 * - Use ECDH (Elliptic-Curve Diffie-Hellman) protocol. Help both parties create
 * a shared secret key by exchanging public keys
 * </p>
 * <p>
 * - Public key: allow to send other party
 * - Private key: keep on the client side
 * - KeyPair: contains both corresponding public and private key
 */
public class X25519Agreement {
    // create pair public and private key
    public static KeyPair genKeyPair() throws NoSuchAlgorithmException {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(AppConstants.X25519_ALGO);
            return generator.genKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e.getMessage());
        }
    }

    // create shared secret for both parties, each of them still owns their private
    // key
    public static byte[] sharedSecretKey(PrivateKey myPrivateKey, PublicKey opponentPublicKey)
            throws NoSuchAlgorithmException, InvalidKeyException {
        KeyAgreement agreement = KeyAgreement.getInstance(AppConstants.X25519_ALGO);
        agreement.init(myPrivateKey);
        agreement.doPhase(opponentPublicKey, true);
        return agreement.generateSecret();
    }
}
