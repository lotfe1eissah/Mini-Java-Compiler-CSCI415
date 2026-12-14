import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Main {
    public static void main(String[] args) {
        String filePath = "test_phase3.txt";
        if (args.length > 0) {
            filePath = args[0];
        }

        try {
            String source = new String(Files.readAllBytes(Paths.get(filePath)));
            SymbolTable lexSymbolTable = new SymbolTable();
            Lexer lexer = new Lexer(source, lexSymbolTable);
            Parser parser = new Parser(lexer);

            ParseTreeNode parseTree = parser.parseProgram();

            if (!lexer.getErrorMessages().isEmpty()) {
                System.out.println("--- Lexical Errors ---");
                for (String err : lexer.getErrorMessages()) {
                    System.out.println(err);
                }
            }

            if (parser.hasErrors()) {
                System.out.println("--- Syntax Errors ---");
                for (String err : parser.getSyntaxErrors()) {
                    System.out.println(err);
                }
            }

            SemanticAnalyzer analyzer = new SemanticAnalyzer();
            analyzer.analyze(parseTree);

            if (!lexer.getErrorMessages().isEmpty() || parser.hasErrors() || analyzer.hasErrors()) {
                if (analyzer.hasErrors()) {
                    System.out.println("--- Semantic Errors ---");
                    for (String err : analyzer.getSemanticErrors()) {
                        System.out.println(err);
                    }
                }
                System.out.println("\nSemantic Analysis completed with " +
                        analyzer.getSemanticErrors().size() + " semantic error(s).");
                analyzer.getGlobalScope().printAllScopes();
                AnnotatedTreePrinter.print(parseTree);
            } else {
                System.out.println("Semantic Analysis Successful. Program is valid.");
                analyzer.getGlobalScope().printAllScopes();
                AnnotatedTreePrinter.print(parseTree);
            }
        } catch (IOException e) {
            System.err.println("Failed to read file: " + e.getMessage());
        }
    }
}
