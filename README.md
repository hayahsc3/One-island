# Ilha

Pílula flutuante no topo da tela (estilo "ilha dinâmica") para Android, feita para o Galaxy S25 Ultra.
Design e código originais.

## O que faz

- **Esconde sozinha** quando não há atividade; só aparece com música, ligação, corrida (Uber/99), entrega (iFood/Uber Eats), navegação, download, carregador ou notificação nova.
- **Toque na câmera** com a pílula escondida abre um cartão com hora, bateria, música e as últimas notificações (dá para desligar).
- Toque na pílula expande; toque no cartão abre o app; deslize para cima dispensa; deslize para os lados troca de atividade.
- Controles de mídia (anterior / play-pause / próxima) e barra de progresso.

## Instalação

1. Faça push para `main`. O GitHub Actions compila e publica o `Ilha.apk` em **Releases** (e em Actions > Artifacts).
2. Instale o APK no celular.
3. Abra o app **Ilha** e ative:
   - **Acessibilidade** > Ilha (usada só para desenhar a pílula por cima da barra de status);
   - **Acesso às notificações** > Ilha.
4. Se o Android bloquear ("configuração restrita"): Informações do app > ⋮ > *Permitir configurações restritas*.
5. Em **Posição e tamanho**, use *Testar pílula* e ajuste até cobrir a câmera frontal.

## Apps ao vivo

Na tela de ajustes há uma lista de pacotes cujas notificações viram atividade ao vivo
(padrão: Uber, Uber Eats, 99 e iFood). Adicione outros separando por vírgula.

## Compilar localmente

```
gradle :app:assembleRelease
```

O APK sai em `app/build/outputs/apk/release/`. A keystore fica em `keystore/ilha.jks`
(senha `ilha1234`), então toda versão nova instala por cima da anterior.
