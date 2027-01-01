package io.craka.os.vision;

import java.util.Locale;

final class Labels {
    static String display(String label, Locale locale) {
        if (!"ru".equals(locale.getLanguage())) return label;
        switch (label.toLowerCase(Locale.ROOT)) {
            case "person": return "человек";
            case "bicycle": return "велосипед";
            case "car": return "автомобиль";
            case "motorcycle": return "мотоцикл";
            case "airplane": return "самолёт";
            case "bus": return "автобус";
            case "train": return "поезд";
            case "truck": return "грузовик";
            case "boat": return "лодка";
            case "traffic light": return "светофор";
            case "fire hydrant": return "пожарный гидрант";
            case "stop sign": return "знак STOP";
            case "parking meter": return "паркомат";
            case "bench": return "скамейка";
            case "bird": return "птица";
            case "cat": return "кошка";
            case "dog": return "собака";
            case "horse": return "лошадь";
            case "sheep": return "овца";
            case "cow": return "корова";
            case "elephant": return "слон";
            case "bear": return "медведь";
            case "zebra": return "зебра";
            case "giraffe": return "жираф";
            case "backpack": return "рюкзак";
            case "umbrella": return "зонт";
            case "handbag": return "сумка";
            case "tie": return "галстук";
            case "suitcase": return "чемодан";
            case "frisbee": return "фрисби";
            case "skis": return "лыжи";
            case "snowboard": return "сноуборд";
            case "sports ball": return "мяч";
            case "kite": return "воздушный змей";
            case "baseball bat": return "бита";
            case "baseball glove": return "бейсбольная перчатка";
            case "skateboard": return "скейтборд";
            case "surfboard": return "доска для сёрфинга";
            case "tennis racket": return "ракетка";
            case "bottle": return "бутылка";
            case "wine glass": return "бокал";
            case "cup": return "чашка";
            case "fork": return "вилка";
            case "knife": return "нож";
            case "spoon": return "ложка";
            case "bowl": return "миска";
            case "banana": return "банан";
            case "apple": return "яблоко";
            case "sandwich": return "сэндвич";
            case "orange": return "апельсин";
            case "broccoli": return "брокколи";
            case "carrot": return "морковь";
            case "hot dog": return "хот-дог";
            case "pizza": return "пицца";
            case "donut": return "пончик";
            case "cake": return "торт";
            case "chair": return "стул";
            case "couch": return "диван";
            case "potted plant": return "комнатное растение";
            case "bed": return "кровать";
            case "dining table": return "стол";
            case "toilet": return "унитаз";
            case "tv": return "телевизор";
            case "laptop": return "ноутбук";
            case "mouse": return "мышь";
            case "remote": return "пульт";
            case "keyboard": return "клавиатура";
            case "cell phone": return "телефон";
            case "microwave": return "микроволновка";
            case "oven": return "духовка";
            case "toaster": return "тостер";
            case "sink": return "раковина";
            case "refrigerator": return "холодильник";
            case "book": return "книга";
            case "clock": return "часы";
            case "vase": return "ваза";
            case "scissors": return "ножницы";
            case "teddy bear": return "плюшевый мишка";
            case "hair drier": return "фен";
            case "toothbrush": return "зубная щётка";
            default: return label;
        }
    }
    private Labels() {}
}
