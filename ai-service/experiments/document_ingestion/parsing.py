from bs4 import BeautifulSoup

htmldoc = """
<html>
    <head>
        <title>Apple Annual Report</title>
    </head>
    <body>
        <nav>Home | About | Contact</nav>

        <h1>Annual Report 2026</h1>

        <h2>Business Overview</h2>
        <p>Apple designs and sells electronic devices.</p>

        <h2>Risk Factors</h2>
        <p>Apple faces strong competition.</p>
        <p>Supply chain disruptions may affect production.</p>

        <footer>Copyright 2026</footer>
    </body>
</html>
"""

unwanted_tags = ["nav", "footer", "script", "style"]

soup = BeautifulSoup(htmldoc, 'html.parser')
soup.title()
soup.find("h1")
soup.find_all("h2")
soup.find_all("p")
soup.find("nav").decompose()
soup.find("footer").decompose()


for unwanted in unwanted_tags:
    elements = soup.find_all(unwanted)

    for element in soup.find_all(unwanted_tags):
        element.decompose()

text = soup.get_text(separator="\n", strip=True)

print(text)


sections = []
current_section = None

elements = soup.find_all(["h2", "p"])

for element in elements:
    if element.name == "h2":
        current_section = {
            "title": element.get_text(strip=True),
            "paragraphs": []
        }
        sections.append(current_section)
    elif element.name == "p":
        current_section["paragraph"].append("p")

