# NewayCore

[![JitPack](https://jitpack.io/v/NewayMC/NewayCore.svg)](https://jitpack.io/#NewayMC/NewayCore)
[![CodeFactor](https://www.codefactor.io/repository/github/newaymc/newaycore/badge)](https://www.codefactor.io/repository/github/newaymc/newaycore)

Библиотека для проектов NewayMC Studios

#### ‼️ ВНИМАНИЕ ‼️ ДАННЫЙ МОД ИЗНАЧАЛЬНО НЕ ПРЕДНАЗНАЧЕН ДЛЯ ПУБЛИЧНОГО ИСПОЛЬЗОВАНИЯ, А СОЗДАН ИСКЛЮЧИТЕЛЬНО ДЛЯ РЕШЕНИЯ ОЧЕНЬ КОНКРЕТНЫХ ЗАДАЧ. 
#### ‼️ МНОГИЕ ФУНКЦИИ ДОРАБАТЫВАЮТСЯ ПО МЕРЕ РАЗРАБОТКИ ОСНОВНОГО ПРОЕКТА. ‼️

## Структура ( см. src )
- `ai` - ИИ для сущностей с огнестрельным оружием из TaCZ
- `files` - взаимодействия с файлами ( архивирование zstd и база данных H2 )
- `worlds` - датаген для измерений + их загрузчик

## Использование
```groovy
repositories {
    mavenCentral()
	maven { url 'https://jitpack.io' }
}

dependencies {
    implementation 'com.github.NewayMC:NewayCore:5.5.1'
}
```

## Лицензия
Apache-2.0 License