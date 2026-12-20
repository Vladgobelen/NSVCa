#!/usr/bin/env bash

# Имя выходного файла
OUTPUT_FILE="output.txt"

# Очищаем/создаем файл и добавляем заголовок
> "$OUTPUT_FILE"
echo "# 📦 Android Project Export: $(date)" >> "$OUTPUT_FILE"
echo "# 📂 Root: $(pwd)" >> "$OUTPUT_FILE"
echo "" >> "$OUTPUT_FILE"

# Находим все релевантные файлы, исключая папки сборки и системные каталоги
find . -type f \( \
    -name "*.kt" -o -name "*.java" -o -name "*.xml" -o \
    -name "*.gradle" -o -name "*.gradle.kts" -o -name "*.properties" -o \
    -name "*.pro" -o -name "*.json" -o -name "*.kts" -o \
    -name "*.txt" -o -name "*.md" -o -name "*.yaml" -o -name "*.yml" \
\) \
-not -path "*/build/*" \
-not -path "./.gradle/*" \
-not -path "./.idea/*" \
-not -path "./.git/*" \
-not -name "$OUTPUT_FILE" \
| sort | while IFS= read -r file; do
    echo "// ==========================================" >> "$OUTPUT_FILE"
    echo "// 📄 ${file#./}" >> "$OUTPUT_FILE"
    echo "// ==========================================" >> "$OUTPUT_FILE"
    cat "$file" >> "$OUTPUT_FILE"
    printf "\n\n" >> "$OUTPUT_FILE"
done

echo "✅ Готово! Файл сохранён: $(pwd)/$OUTPUT_FILE"