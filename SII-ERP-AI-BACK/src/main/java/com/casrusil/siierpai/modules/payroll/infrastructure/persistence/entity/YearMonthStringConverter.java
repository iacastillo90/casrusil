package com.casrusil.siierpai.modules.payroll.infrastructure.persistence.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.time.YearMonth;

/** Guarda un {@link YearMonth} como "AAAA-MM". */
@Converter
public class YearMonthStringConverter implements AttributeConverter<YearMonth, String> {

    @Override
    public String convertToDatabaseColumn(YearMonth attribute) {
        return attribute == null ? null : attribute.toString();
    }

    @Override
    public YearMonth convertToEntityAttribute(String dbData) {
        return dbData == null || dbData.isBlank() ? null : YearMonth.parse(dbData);
    }
}
