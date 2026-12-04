# AURA в Linux

С 0.2.2 рабочий стол, панель поиска и панели OWL используют одно изображение обоев и учитывают положение поверхности в окне. Линза рассчитывает изгиб и блик по скруглённому краю. При свайпе источник смещается вместе с обоями. Для обоев, которые рисует системный процесс, применяется штатное оформление лаунчера. На Android ниже 13 для статичных обоев доступна полупрозрачная поверхность.

Встроенный терминал рисует символы, выделение и цветные клетки через существующий NativeTerminalView. Меняется прозрачность его базового фона. Нижний слой находится в Compose и отображает результат AGSL.

Для Linux-приложений, рисующих окна Wayland, режим AURA использует прозрачный TextureView и существующий WindowRenderer. Альфа-канал приложения сохраняется. Вокруг непрозрачных окон эффект виден в рамке и заголовке. Режим «Выключено» возвращает штатный SurfaceView и плотный фон. Координаты вращения экрана и область над IME рассчитываются по измеренному размеру окна.

Вход шейдера — bitmap выбранного изображения или фона Omarchy. При отсутствии изображения используется встроенный образец с диагональными линиями. Линза смещает координаты выборки, смешивает каналы с небольшим разносом и добавляет краевой блик. Ice использует локальный наклон граней, Rain — локальное преломление капель. В студии касание запускает короткую волну. Режим энергосбережения, повышенная температура и настройка уменьшения движения отключают эту анимацию. Для Android 10–12 используется изображение с тонировкой.

Собственное изображение декодируется в рабочем потоке до 1600 пикселей по длинной стороне и хранится в каталоге приложения. Студия сохраняет интенсивность, материал и опцию движения. Для каждой сессии обновляется только слой фона, а текст и содержимое Linux-приложения остаются резкими.

Референс визуального направления — [AURA GLASS](https://github.com/crakacr-alt/AuraGlass), ревизия ef779c6.

## Обои CRAKA

Штатный фон сгенерирован встроенным ImageGen и сохранён в `app/src/main/assets/craka/aura-wallpaper.webp`. В AURA Studio доступны обои CRAKA, обои темы и собственное фото.

Запрос для ImageGen

> Create one original portrait Android wallpaper asset for CRAKA OS, a polished dark engineering launcher with custom refractive liquid-glass surfaces. This is only the background image, absolutely NO text, glyphs, logos, widgets, interface, clocks, lines of code, borders, or watermarks. Composition must survive centered ultra-wide landscape crop of its middle: mostly rich almost-black midnight navy #080d1a and deep blue graphite, a huge continuous flowing curved ribbon of smoked translucent indigo glass enters subtly from lower left, arcs diagonally toward center-right, where a precise narrow cool periwinkle refractive highlight and a little distant jade glow reveal its curved edge. The background around it softly shifts through a dark violet gradient, with a second broad deep blue illuminated plane for a slick layered optical effect. Photorealistic 3D product material, clean geometry, smooth tonal gradients, measured glossy reflections, intense darks, restraint. Keep top quarter dark and quiet for readable widgets, center has distinctive controlled shapes that can be refracted through overlaid cards, bottom dark again. Premium OLED aesthetic, no stars, people, city, sparks, fine noise, or excessive contrast, avoid pure white patches. Vertically framed 2:3 or taller.
