-- Local development only: sample skills and interests for onboarding.
-- Idempotent: existing names (case-insensitive) are skipped.

INSERT INTO skills (id, name, description, created_at)
SELECT gen_random_uuid(), name, description, now()
FROM (VALUES
    ('Java', 'Backend на Java, Spring'),
    ('Kotlin', 'Android, KMP, backend на Kotlin'),
    ('Python', 'Скрипты, backend, анализ данных'),
    ('C++', 'Системное программирование, олимпиадки'),
    ('Go', 'Сервисы и инфраструктура на Go'),
    ('JavaScript', NULL),
    ('TypeScript', NULL),
    ('React', 'Веб-фронтенд на React'),
    ('Vue', 'Веб-фронтенд на Vue'),
    ('Android', 'Нативная разработка под Android'),
    ('iOS', 'Swift, SwiftUI'),
    ('Flutter', NULL),
    ('Spring Boot', NULL),
    ('SQL', 'PostgreSQL, проектирование схем, запросы'),
    ('Docker', NULL),
    ('Kubernetes', NULL),
    ('DevOps', 'CI/CD, деплой, мониторинг'),
    ('Linux', NULL),
    ('Git', NULL),
    ('Machine Learning', 'Классический ML, scikit-learn'),
    ('Deep Learning', 'PyTorch, нейросети'),
    ('Data Analysis', 'Pandas, визуализация, статистика'),
    ('Computer Vision', NULL),
    ('NLP', 'Обработка естественного языка, LLM'),
    ('Algorithms', 'Алгоритмы и структуры данных'),
    ('Competitive Programming', 'Олимпиадное программирование'),
    ('Information Security', 'CTF, пентест, безопасная разработка'),
    ('Embedded', 'Микроконтроллеры, электроника'),
    ('Game Development', 'Unity, Unreal, геймдизайн'),
    ('UI/UX Design', 'Интерфейсы, прототипы, Figma'),
    ('Graphic Design', NULL),
    ('3D Modeling', 'Blender и другие 3D-редакторы'),
    ('Product Management', 'Гипотезы, метрики, роадмап'),
    ('Project Management', 'Планирование, сроки, координация команды'),
    ('QA', 'Ручное и автоматизированное тестирование'),
    ('System Analysis', 'Требования, BPMN, UML'),
    ('Mathematics', NULL),
    ('Physics', NULL),
    ('Copywriting', 'Тексты, посты, документация'),
    ('Public Speaking', 'Питчи и выступления'),
    ('Marketing', 'SMM, продвижение, аналитика'),
    ('Video Editing', NULL)
) AS seed(name, description)
ON CONFLICT ((lower(name))) DO NOTHING;

INSERT INTO interests (id, name, description, created_at)
SELECT gen_random_uuid(), name, description, now()
FROM (VALUES
    ('Хакатоны', NULL),
    ('Стартапы', NULL),
    ('Олимпиады', NULL),
    ('Наука и исследования', NULL),
    ('Искусственный интеллект', NULL),
    ('Робототехника', NULL),
    ('Кибербезопасность', NULL),
    ('Геймдев', NULL),
    ('Видеоигры', NULL),
    ('Настольные игры', NULL),
    ('Open Source', NULL),
    ('Дизайн', NULL),
    ('Фотография', NULL),
    ('Кино', NULL),
    ('Сериалы', NULL),
    ('Аниме', NULL),
    ('Музыка', NULL),
    ('Концерты', NULL),
    ('Книги', NULL),
    ('Философия', NULL),
    ('Психология', NULL),
    ('Иностранные языки', NULL),
    ('Путешествия', NULL),
    ('Спорт', NULL),
    ('Бег', NULL),
    ('Велосипед', NULL),
    ('Йога', NULL),
    ('Танцы', NULL),
    ('Кулинария', NULL),
    ('Кофе', NULL),
    ('Волонтёрство', NULL),
    ('Предпринимательство', NULL),
    ('Финансы и инвестиции', NULL),
    ('Мемы', NULL)
) AS seed(name, description)
ON CONFLICT ((lower(name))) DO NOTHING;

SELECT
    (SELECT count(*) FROM skills) AS skills,
    (SELECT count(*) FROM interests) AS interests,
    (SELECT count(*) FROM goals) AS goals;
