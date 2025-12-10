package org.springframework;

import org.springframework.beans.MyTestBean;
import org.springframework.beans.factory.xml.XmlBeanFactory;
import org.springframework.core.io.ClassPathResource;

public class Main {
	public static void main(String[] args) {
		XmlBeanFactory bf = new XmlBeanFactory(new ClassPathResource("beans.xml"));
		MyTestBean myTestBean = bf.getBean("myTestBean", MyTestBean.class);
		System.out.println(myTestBean.getName());
	}
}