import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class VideoSearch {
    private static final int PORT = 8080;
    private static final String YOUTUBE_API_URL = "https://www.googleapis.com/youtube/v3/search?part=snippet&maxResultis=5&type=video&q=";

    private static String API_KEY = null;

    public static void main(String[] args) {
        if(!carregarApiKey()){
            System.err.println("ERRO: Não foi possivel carregar a Chave de API.");
            System.err.println("Certifique-se de que o arquivo 'token.txt' existe e contém a Chave da Youtube Data API v3.");
            return;
        }

        try{
            HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
            server.createContext("/", new VideoSearchHandler());

            server.setExecutor(null);
            server.start();

            System.out.println("Servidor de Busca de Videos iniciado com sucesso!");
            System.out.println("Acesse no navegador: http:localhost:" + PORT);
        }catch (IOException e){
            System.err.println("Erro ao iniciar o servidor: " + e.getMessage());
        }
    }

    private static boolean carregarApiKey(){
        try{
            Path tokenPath = Path.of("token.txt");
           if(Files.exists(tokenPath)){
               API_KEY = Files.readString(tokenPath).trim();
               if (API_KEY.startsWith("#") || API_KEY.isEmpty()){
                   System.err.println("AVISO: O token em 'token.txt' está inválido. Cole a vhave de API correta.");
                   return false;
               }
               return true;
           }
           return false;
        }catch (IOException e){
            System.err.println("Erro ao ler o arquivo 'token.txt': " + e.getMessage());
            return false;
        }
    }

    static class VideoSearchHandler implements HttpHandler{
        @Override
        public void handle(HttpExchange exchange) throws IOException{
            if (!exchange.getRequestMethod().equalsIgnoreCase("GET")){
                enviarResposta(exchange, 405, "Método não permitido. Use GET.");
                return;
            }
            String query = extrairQuery(exchange.getRequestURI().getRawQuery());

            System.out.println("DEBUG: Termo de busca extraido: '" + query + "'");

            String htmlContent;

            if (query.isEmpty()){
                htmlContent = gerarPaginaInicial(null,"");
            }else {
                try {
                    String jsonResults = buscarVideosApi(query);
                    htmlContent = gerarPaginaInicial(jsonResults, query);
                }catch (IOException | InterruptedException e){
                    System.err.println("Erro ao processar requisição: " +e.getMessage());
                    if (e.getMessage().contains("Status")) {
                        htmlContent = gerarPaginaDeErro(e.getMessage());
                    }else {
                        htmlContent = gerarPaginaDeErro("Erro interno do servidor ao buscar video da API." +
                                "Verifique o console para detalhes da exceção (como problemas de parse do JSON/Regex).");
                    }
                }
            }
            enviarResposta(exchange, 200, htmlContent);
        }
    }

    private static String extrairQuery(String requestQuery){
        if (requestQuery == null || requestQuery.isEmpty()) return "";

        try {
            String decodedQuery = URLDecoder.decode(requestQuery, StandardCharsets.UTF_8);
            String[] params = decodedQuery.split("&");

            for (String param : params){
                if (param.startsWith("q=")){
                    return param.substring(2).trim();
                }
            }
        }catch (Exception e){
            System.err.println("Erro ao decodificar ou extrair query: " + e.getMessage());
        }
        return "";
    }

    private static String buscarVideosApi(String query) throws IOException, InterruptedException{
        HttpClient client = HttpClient.newHttpClient();
        String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8);
        String finalUrl = YOUTUBE_API_URL + encodedQuery + "&key=" + API_KEY;
        System.out.println("DEBUG : URL da API: " + finalUrl);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(finalUrl))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        System.out.println("DEBUG: Status da Resposta da API: " + response.statusCode());

        if (response.statusCode() != 200){
            throw new IOException("Falha na API do Youtube. Status: " + response.statusCode() +
                    ". Verifique se a chave de API está correta e a api 'Youtube Data API v3 está ativada no sei projeto Google Cloud.");

        }
        return response.body();
    }

    private static String gerarResultadoHtml(String json){
        StringBuilder htmlResults = new StringBuilder();
        String regex = "\"videoId\"\\s*:\\s*'([^']*)'\\s*,\\s*'title'\\s*:\\s*'([^']*)'\\s*,\\s*'default'\\s*:\\s*'([^']*)'\\s*,\\s*'url'\\s*:\\s*'([^']*)'";


        Pattern videoPattern = Pattern.compile(regex, Pattern.DOTALL);
        Matcher matcher = videoPattern.matcher(json);

        int count = 0;
        while (matcher.find()){
            count++;
            String videoId = matcher.group(1);
            String title = matcher.group(2).replaceAll("\\\\\"", "\"").replaceAll("\\\\", "");
            String thumbnailUrl = matcher.group(3);

            htmlResults.append("<div class= 'video-card bg-white p-4 rounded-xl shadow-lg hover:shadow-xl transition duration-300 " +
                   "transform hover:scale-[1.01]'>");
            htmlResults.append("    <a href='#' onclick=\"document.getElementBuId('videoPlayer').src=https://www.youtube.com/embed/" +
                  videoId + "'; document.getEle,emtById('videoPlayer').classList.remove('hidden'); window.scrollTo(0, 0);" +
                    "return false;\" class='flex-col md:flex-row items-start md:space-x-4'>");
            htmlResults.append("    <img src='" + thumbnailUrl + "' alt='thumbnail do video' class= w-full md:w-40 h-auto rounded-lg" +
                    "object-cover mb-4 md:mb-0>");
            htmlResults.append("    <div class'flex-grow'>");
            htmlResults.append("       <h3 class='text-lg font-bold text-gray-900 line-clamp-2'>" + title +"</h3>");
            htmlResults.append("   </div>");
            htmlResults.append("  </a>");
            htmlResults.append("</div>");

        }
        System.out.println("DEBUG: Videos encontrados e formatados em HTML: "+ count);
        if (count == 0){
            System.err.println("ERRO de PARSE: Nenhum video foi extraido do JSON. O padrão Regex pode estar incorreto ou o JSON não " +
                   "contém os cmapos esperados.");
            return "<p class='text=red=500 frpmt-semibold'> Nenhum video encontrado. (ERRO de PARSE: Verfique o console)</p>";
        }
        return htmlResults.toString();
    }
    private static String gerarPaginaInicial(String jsonResults, String currentQuery){
        String resultsHtml = "";
        String videoPlayer = "<div class='hiden text-center p-8 bg-gray-200 rounded-lg>Clique em um video para carregar o player.</div>";

        if (jsonResults != null){
            resultsHtml = gerarResultadoHtml(jsonResults);
            videoPlayer = "<iframe id ='videoPlayer' class'w-full h[50vh] min-h80 rounded-xl shadow-2xl border-4 border-red-600' " +
                    "src='' framerborder='0' allow'autoplay'; encrypted-media' allowfullscreen></iframe>";
        }
        return "<!DOCTYPE html>" +
                "<html lang='pt-br'>"+
                "<head>"+
                "<meta charset='UTF-8'>"+
                "<meta name='viewport' content='width=device-width, initial-scale=1.0'>"+
                "<title>Busca de Videos Youtube (Java Web Service)</title>"+
                "<script src='https://cdn.tailwindcss.com'></script>"+
                "<style>"+
                "  body {font-family: 'Inter', 'sans-serif; background-color:#f8fafc;}"+
                "</style>"+
                "</head>"+
                "<body class='p-4 sm:p-8'>"+
                "<div class='max-w-6xl mx-auto'>"+
                "<h1 class='text-3xl sm:text-4xl font-extrabold text-gray-800 mb-6 border-b-4 border-red-500 pb-2 flex items-center'>"+
                "<span class='text-red-600 mr-2'></span> Web Service de Vídeos (YouTube)" +
                "</h1>"+
                "</div>"+
                "<p class='text-gray-600 mb-8'> Servidor Java está buscando e formatando os resultados da API do YouTube.</p>"+
                "<!-- Player de Vídeo -->"+
                "<div class='mb-10'>"+
                videoPlayer +
                "</div>"+
                "<!-- Formulário de Busca -->"+
                "<form method='GET' action='/'>"+
                "<input type='text' name='q' placeholder='Digite o que deseja buscar (ex: Programação Backend)' "+
                "'value=' + currentQuery.replace(target, replacement) + ' // Sanitiza as aspas simples' "+
                " class='flex-grow p-3 border-2 border-gray-300 rounded-lg focus:outline-none focus:border-red-500 shadow-inner' required>"+
                "<button type='submit' class='bg-red-600 transition duration-300 shadow-md hover:bg-red-700 text-white font-bold py-3 px-6 rounded-lg'>"+
                "Buscar Vídeos"+
                "</button>"+
                "</form>"+
                "<!-- Área de Resultados -->"+
                "<h2 class='text=2xl font-bold text-gray-800 mb-4>Resultados da Busca</h2"+
                "<div class='space-y-4>"+
                (resultsHtml.isEmpty() ? "<p class='text-gray-500'> Faça uma busca para ver os resultados aqui.</p>" : resultsHtml)+
                "</div>"+
                "</body>"+
                "</html>";

    }

    private static String gerarPaginaDeErro(String message){
        return"<!DOCTYPE html>" +
        "<html lang='pt-br'>"+
                "<head>"+
                "<meta charset='UTF-8'>"+
                "<meta name='viewport' content='width=device-width, initial-scale=1.0'>"+
                "<title>Erro no web Service</title>"+
                "<script src='https://cdn.tailwindcss.com'></script>"+
                "</head>"+
                "<body class='p-8 bg-red-100'>"+
                "<div class='max-w-xl mx-auto p-6 bg-white rounded-xl shadow-lg border-4 border-red-500'>"+
                "<h1> class='text3xl font-bold rext-red-600 mb-4'>Erro Critico do Servidor</h1>"+
                "<p class='text-gray-700'>" + message + "</p>"+
                "<p class='text-sm mt-4 text-red-500'>Verifique seu console Java para detalhes da esceção.</p>"+
                "</div>"+
                "</body>"+
                "</html>";

    }

    private static void enviarResposta(HttpExchange exchange, int statusCode, String response) throws IOException{
       exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
       exchange.sendResponseHeaders(statusCode, response.getBytes(StandardCharsets.UTF_8).length);
       try (OutputStream os = exchange.getResponseBody()){
           os.write(response.getBytes(StandardCharsets.UTF_8));
       }
    }
}