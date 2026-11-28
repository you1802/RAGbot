package you.ragbot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static you.ragbot.config.Constants.DOCUMENTS_PATH;

@SpringBootApplication
public class RagbotApplication {

	public static void main(String[] args) throws IOException {
		Files.createDirectories(Path.of(DOCUMENTS_PATH)); // 起動時にドキュメント保存用ディレクトリがなければ作成する
		SpringApplication.run(RagbotApplication.class, args);
	}

}
