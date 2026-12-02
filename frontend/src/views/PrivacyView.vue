<script setup lang="ts">
import BrandMark from '../components/ui/BrandMark.vue'
</script>

<!-- Descreve o que o código FAZ (ADR 0031). Mudou o código, muda este texto. -->
<template>
  <main id="conteudo" class="privacy" tabindex="-1">
    <RouterLink to="/" aria-label="Shipfight, página inicial"><BrandMark /></RouterLink>
    <article>
      <h1>Privacidade</h1>
      <p class="lead">O que o Shipfight guarda sobre você durante o beta, por quê e como apagar.</p>

      <h2>O que guardamos</h2>
      <ul>
        <li><strong>Conta:</strong> e-mail, nome de exibição e a senha cifrada com BCrypt. Ninguém, nem o organizador, consegue ler a senha.</li>
        <li><strong>Partidas:</strong> desafio, linguagem, notas, tempos e o resultado de cada caso de teste.</li>
        <li><strong>Código enviado:</strong> cada .zip, inclusive os de teste, para avaliar e para conferir uma nota contestada.</li>
        <li><strong>Relatos:</strong> o texto que você escreve em “Relatar problema”, com a página e a partida em que estava.</li>
        <li><strong>Registro de segurança:</strong> entradas, cadastros e envios, com o endereço IP. Fica em arquivos de tamanho limitado, sobrescritos conforme chegam registros novos.</li>
      </ul>

      <h2>O que não fazemos</h2>
      <ul>
        <li>Não há anúncios, rastreadores nem scripts de terceiros. As fontes são servidas pelo próprio Shipfight.</li>
        <li>Os únicos cookies são o da sessão e o da proteção contra falsificação de requisição.</li>
        <li>O adversário de um duelo vê seu nome e sua nota, nunca o seu código.</li>
      </ul>

      <h2>Como apagar</h2>
      <p>Em <RouterLink class="link" :to="{ name: 'account' }">Conta</RouterLink>, “Excluir conta” apaga o e-mail, o nome e todo código enviado.
        As partidas continuam no histórico de quem jogou com você, como “Conta excluída”. Cópias nos backups do banco somem quando o backup é descartado: 14 dias, no servidor.</p>
    </article>
  </main>
</template>

<style scoped>
.privacy { max-width: 720px; margin-inline: auto; padding: 2rem var(--gutter) 5rem; display: grid; gap: 2.5rem; }
.privacy > a { width: fit-content; }
article { display: grid; gap: 1rem; }
.lead { color: var(--silver-2); font-size: 1.0625rem; }
h2 { margin-top: 1.25rem; }
ul { display: grid; gap: .6rem; padding-left: 1.2rem; list-style: disc; color: var(--silver); }
strong { color: var(--white); font-weight: 600; }
p { color: var(--silver); max-width: 65ch; }
</style>
