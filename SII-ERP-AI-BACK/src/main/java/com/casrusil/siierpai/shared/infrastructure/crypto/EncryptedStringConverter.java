package com.casrusil.siierpai.shared.infrastructure.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

/** Cifra en la base una columna de texto con {@link SecretCipher}. */
@Component
@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {

    private final SecretCipher cipher;

    public EncryptedStringConverter(SecretCipher cipher) {
        this.cipher = cipher;
    }

    @Override
    public String convertToDatabaseColumn(String attribute) {
        return cipher.encryptString(attribute);
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        return cipher.decryptString(dbData);
    }
}
