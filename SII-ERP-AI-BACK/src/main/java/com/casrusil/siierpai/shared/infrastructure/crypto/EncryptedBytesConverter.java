package com.casrusil.siierpai.shared.infrastructure.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

/** Cifra en la base una columna binaria con {@link SecretCipher}. */
@Component
@Converter
public class EncryptedBytesConverter implements AttributeConverter<byte[], byte[]> {

    private final SecretCipher cipher;

    public EncryptedBytesConverter(SecretCipher cipher) {
        this.cipher = cipher;
    }

    @Override
    public byte[] convertToDatabaseColumn(byte[] attribute) {
        return cipher.encrypt(attribute);
    }

    @Override
    public byte[] convertToEntityAttribute(byte[] dbData) {
        return cipher.decrypt(dbData);
    }
}
