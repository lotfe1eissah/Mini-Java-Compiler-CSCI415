import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;

public class Main {
    public static void main(String[] args) {
        String filePath = "test_phase2.txt";
        if (args.length > 0) {
            filePath = args[0];
        }

        try {
            String source = new String(Files.readAllBytes(Paths.get(filePath)));
            SymbolTable lexSymbolTable = new SymbolTable();
            Lexer lexer = new Lexer(source, lexSymbolTable);
            Parser parser = new Parser(lexer);

            ParseTreeNode parseTree = parser.parseProgram();

            boolean hasLexErrors = !lexer.getErrorMessages().isEmpty();
            boolean hasSyntaxErrors = parser.hasErrors();

            if (!hasLexErrors && !hasSyntaxErrors) {
                System.out.println("Syntax Analysis Successful.");
                System.out.println("\n--- Parse Tree ---");
                parseTree.printTree("");
            } else {
                if (hasLexErrors) {
                    System.out.println("--- Lexical Errors ---");
                    for (String err : lexer.getErrorMessages()) {
                        System.out.println(err);
                    }
                }
                if (hasSyntaxErrors) {
                    System.out.println("--- Syntax Errors ---");
                    for (String err : parser.getSyntaxErrors()) {
                        System.out.println(err);
                    }
                }
                System.out.println("\nSyntax Analysis completed with " + parser.getSyntaxErrors().size() + " syntax error(s).");
                System.out.println("\n--- Recovered Parse Tree ---");
                parseTree.printTree("");
            }
        } catch (IOException e) {
            System.err.println("Failed to read file: " + e.getMessage());
        }
    }
}
