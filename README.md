# 📋 Sistema Gerenciador de Tarefas Online

Projeto desenvolvido para a disciplina de **Projeto Integrador IIIB**.

## 📖 Sobre o Projeto
O sistema foi criado para atender a uma demanda de gestão de projetos e tarefas da **Associação Comunitária Vila Esperança** (estudo de caso). A ONG enfrentava problemas com perda de prazos e falta de controle das atividades realizadas via WhatsApp e cadernos. A solução centraliza essas informações em uma plataforma web simples e intuitiva.

## ✨ Funcionalidades
- **Autenticação:** Cadastro e login de usuários (com controle de sessão via Token).
- **Projetos:** Criação de projetos com prazos e atribuição de múltiplos membros.
- **Tarefas:** Criação, atribuição, acompanhamento e conclusão de tarefas.
- **Quadro Kanban:** Visualização dinâmica com colunas "A fazer", "Em andamento" e "Concluído"
- **Calendário:** Integração de prazos e entregas em uma visão mensal.

## 🛠️ Tecnologias Utilizadas
- **Backend:** Java (JDK 25+) utilizando a API nativa `com.sun.net.httpserver` (sem frameworks externos).
- **Frontend:** HTML5, CSS3 e JavaScript (Vanilla).
- **Persistência de Dados:** Arquivos de texto (`.txt`) gerados automaticamente na pasta `/data`.
- **Gestão do Projeto:** Trello ( https://trello.com/invite/b/6b16d8bd00558f7dba2fc623/ATTI31eb01465d4dc85c5ee93b8246f1618d1D8B1C91/projeto-integrador-iiib ) (Kanban) e GitHub.

## 🚀 Como Executar o Projeto (Localmente)
Como o backend é feito em Java, o projeto **não roda diretamente no GitHub Pages**. Para testar, você precisa ter o **JDK instalado** (versão 17 ou superior).

Abra o terminal na raiz do projeto e siga os passos:

1. Criar a pasta de saída (out):
mkdir out

2. Compilar o código Java:
javac --release 25 -d out src/App.java

3. Executar o servidor:
java -cp out App

4. Acessar no navegador:
Abra o navegador e acesse: http://localhost:8080

